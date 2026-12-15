package id.guiltyears

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

data class PlayerUiState(
    val queue: List<Track> = emptyList(),
    val baseQueue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val repeat: String = "off",
    val shuffled: Boolean = false,
    val library: LibraryData = LibraryData(),
    val search: SearchOutcome = SearchOutcome(),
    val searching: Boolean = false,
    val lyrics: List<LyricLine> = emptyList(),
    val message: String = "",
    val coreVersion: String = "",
    val bufferedMs: Long = 0,
    val sleepTimerMin: Int = 0,
    val downloading: Set<String> = emptySet(),
    val resolving: Boolean = false,
) {
    val current: Track? get() = queue.getOrNull(currentIndex)
}

class PlayerViewModel(app: Application) : AndroidViewModel(app) {
    private val store = LibraryStore(app)
    private val _state = MutableStateFlow(
        PlayerUiState(
            library = store.load(),
            coreVersion = runCatching { CoreBridge.coreVersion() }.getOrDefault("?"),
        ),
    )
    val state: StateFlow<PlayerUiState> = _state

    private var controller: MediaController? = null

    init {
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        future.addListener({
            controller = runCatching { future.get() }.getOrNull()
            controller?.setPlaybackSpeed(_state.value.library.settings.playbackSpeed)
            applySkipSilence(_state.value.library.settings.skipSilence)
            controller?.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _state.update { it.copy(isPlaying = isPlaying) }
                }

                override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                    val idx = controller?.currentMediaItemIndex ?: return
                    _state.update { s ->
                        if (idx in s.queue.indices && idx != s.currentIndex) {
                            s.copy(currentIndex = idx, positionMs = 0)
                        } else s
                    }
                    refreshLyrics()
                }
            })
        }, MoreExecutors.directExecutor())

        viewModelScope.launch {
            while (true) {
                delay(500)
                val c = controller ?: continue
                _state.update {
                    it.copy(
                        positionMs = c.currentPosition.coerceAtLeast(0),
                        durationMs = c.duration.takeIf { d -> d > 0 } ?: it.durationMs,
                        bufferedMs = c.bufferedPosition.coerceAtLeast(0),
                        isPlaying = c.isPlaying,
                    )
                }
                maybeCrossfade(c)
                maybeScrobble()
            }
        }
    }

    override fun onCleared() {
        controller?.release()
        super.onCleared()
    }

    private fun persist() = store.save(_state.value.library)

    fun playTracks(tracks: List<Track>, startIndex: Int) {
        val downloaded = _state.value.library.downloads.associateBy { it.id }
        val withDownloads = tracks.map { t ->
            downloaded[t.id]?.takeIf { File(it.streamUrl).exists() } ?: t
        }
        val startTrack = withDownloads.getOrNull(startIndex)
        if (startTrack != null && !startTrack.playable) {
            resolveAndPlay(withDownloads, startIndex)
            return
        }
        val playable = withDownloads.filter { it.playable }
        if (playable.isEmpty()) {
            _state.update { it.copy(message = "Lagu ini belum punya stream yang bisa diputar.") }
            return
        }
        val adjustedStart = playable.indexOfFirst { it.id == startTrack?.id }
            .takeIf { it >= 0 } ?: startIndex
        val start = adjustedStart.coerceIn(0, playable.lastIndex)
        val plan = runCatching {
            CoreBridge.queue(
                playable.map { it.id }, playable.map { it.id }, start,
                _state.value.repeat, false, "jump", index = start,
            )
        }.getOrNull()
        val current = plan?.optInt("current", start) ?: start
        _state.update {
            it.copy(
                queue = playable, baseQueue = playable, currentIndex = current,
                shuffled = false, positionMs = 0,
                durationMs = playable[current].durationMs, message = "",
            )
        }
        val c = controller
        if (c == null) {
            _state.update { it.copy(message = "Player belum siap, coba lagi sebentar.") }
            return
        }
        c.setMediaItems(playable.map { it.toMediaItem() }, current, 0)
        c.repeatMode = repeatMode(_state.value.repeat)
        c.prepare()
        c.play()
        addHistory(playable[current].id)
        scrobbledFor = null
        refreshLyrics()
    }

    /** Resolve a stream URL for a live-search track via the configured
     *  InnerTube-style player endpoint, then play. Honest errors. */
    private fun resolveAndPlay(tracks: List<Track>, startIndex: Int) {
        val settings = _state.value.library.settings
        val target = tracks[startIndex]
        if (settings.searchEndpoint.isBlank() || settings.searchApiKey.isBlank()) {
            _state.update {
                it.copy(message = "Stream belum tersedia: konfigurasi search live di Settings.")
            }
            return
        }
        _state.update { it.copy(resolving = true, message = "Mengambil stream…") }
        viewModelScope.launch {
            val resolved = withContext(Dispatchers.IO) {
                runCatching { resolveStream(settings, target) }
            }
            _state.update { it.copy(resolving = false) }
            resolved.onSuccess { url ->
                if (url.isNullOrBlank()) {
                    _state.update {
                        it.copy(
                            message = "Stream tidak tersedia untuk lagu ini " +
                                "(respons player tanpa format audio langsung).",
                        )
                    }
                } else {
                    val updated = tracks.map {
                        if (it.id == target.id) it.copy(streamUrl = url) else it
                    }
                    playTracks(updated, startIndex)
                }
            }.onFailure { e ->
                _state.update { it.copy(message = "Gagal mengambil stream: ${e.message}") }
            }
        }
    }

    private fun resolveStream(settings: AppSettings, track: Track): String? {
        val endpoint = settings.searchEndpoint.trimEnd('/')
        val url = URL("$endpoint/player?key=${settings.searchApiKey}")
        val body = JSONObject()
            .put(
                "context",
                JSONObject().put(
                    "client",
                    JSONObject()
                        .put("clientName", "WEB_REMIX")
                        .put("clientVersion", "1.0")
                        .put("hl", "id"),
                ),
            )
            .put("videoId", track.id)
        val text = httpPostJson(settings, url, body) ?: return null
        val root = JSONObject(text)
        val formats = root.optJSONObject("streamingData")
            ?.optJSONArray("adaptiveFormats") ?: return null
        data class Fmt(val url: String, val bitrate: Int)
        val audio = mutableListOf<Fmt>()
        for (i in 0 until formats.length()) {
            val f = formats.optJSONObject(i) ?: continue
            val mime = f.optString("mimeType")
            val direct = f.optString("url")
            if (mime.startsWith("audio/") && direct.isNotBlank()) {
                audio += Fmt(direct, f.optInt("bitrate"))
            }
        }
        if (audio.isEmpty()) return null
        val quality = if (isWifi()) settings.wifiQuality else settings.mobileQuality
        val sorted = audio.sortedBy { it.bitrate }
        return when (quality) {
            "Rendah" -> sorted.first().url
            "Sedang" -> sorted[sorted.size / 2].url
            else -> sorted.last().url
        }
    }

    private fun isWifi(): Boolean {
        val cm = getApplication<Application>()
            .getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return true
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    private fun proxyFor(settings: AppSettings): Proxy? {
        val port = settings.proxyPort.toIntOrNull() ?: return null
        if (settings.proxyHost.isBlank() || port !in 1..65535) return null
        val type = when (settings.proxyType) {
            "HTTP" -> Proxy.Type.HTTP
            "SOCKS5" -> Proxy.Type.SOCKS
            else -> return null
        }
        return Proxy(type, InetSocketAddress(settings.proxyHost.trim(), port))
    }

    private fun openConn(settings: AppSettings, url: URL): HttpURLConnection {
        val proxy = proxyFor(settings)
        val conn = if (proxy != null) url.openConnection(proxy) else url.openConnection()
        return (conn as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("User-Agent", "GuiltyEars/0.1")
        }
    }

    private fun httpPostJson(settings: AppSettings, url: URL, body: JSONObject): String? {
        val conn = openConn(settings, url).apply {
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }
        conn.outputStream.use { it.write(body.toString().toByteArray()) }
        if (conn.responseCode !in 200..299) {
            throw IllegalStateException("HTTP ${conn.responseCode}")
        }
        return conn.inputStream.bufferedReader().readText()
    }

    private fun Track.toMediaItem(): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setUri(streamUrl)
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(title).setArtist(artist).setAlbumTitle(album).build(),
        )
        .build()

    private fun repeatMode(repeat: String): Int = when (repeat) {
        "all" -> Player.REPEAT_MODE_ALL
        "one" -> Player.REPEAT_MODE_ONE
        else -> Player.REPEAT_MODE_OFF
    }

    fun togglePlay() {
        val c = controller ?: return
        if (_state.value.queue.isEmpty()) {
            playTracks(SampleCatalog.tracks, 0)
            return
        }
        if (c.isPlaying) c.pause() else c.play()
    }

    private fun queueAction(action: String, index: Int = 0) {
        val s = _state.value
        if (s.queue.isEmpty()) return
        val plan = runCatching {
            CoreBridge.queue(
                s.queue.map { it.id }, s.baseQueue.map { it.id }, s.currentIndex,
                s.repeat, s.shuffled, action, index = index,
                seed = System.nanoTime(),
            )
        }.getOrNull() ?: return
        val ids = plan.optJSONArray("items") ?: return
        val byId = (s.queue + s.baseQueue).associateBy { it.id }
        val newQueue = List(ids.length()) { byId[ids.optString(it)] }.filterNotNull()
        val newCurrent = plan.optInt("current", s.currentIndex)
        val newShuffled = plan.optBoolean("shuffled", s.shuffled)
        val orderChanged = newQueue.map { it.id } != s.queue.map { it.id }
        _state.update {
            it.copy(queue = newQueue, currentIndex = newCurrent, shuffled = newShuffled)
        }
        val c = controller ?: return
        when {
            orderChanged -> {
                val pos = c.currentPosition
                c.setMediaItems(newQueue.map { it.toMediaItem() }, newCurrent, pos)
                c.prepare()
                if (s.isPlaying) c.play()
            }
            newCurrent != s.currentIndex -> {
                c.seekTo(newCurrent, 0)
                c.play()
            }
        }
        newQueue.getOrNull(newCurrent)?.let { addHistory(it.id) }
        refreshLyrics()
    }

    fun next() = queueAction("next")
    fun previous() = queueAction("previous")
    fun jumpTo(index: Int) = queueAction("jump", index)
    fun removeFromQueue(index: Int) = queueAction("remove", index)
    fun toggleShuffle() = queueAction(if (_state.value.shuffled) "unshuffle" else "shuffle")

    fun cycleRepeat() {
        val next = when (_state.value.repeat) {
            "off" -> "all"
            "all" -> "one"
            else -> "off"
        }
        _state.update { it.copy(repeat = next) }
        controller?.repeatMode = repeatMode(next)
    }

    fun seekTo(ms: Long) {
        controller?.seekTo(ms)
        _state.update { it.copy(positionMs = ms) }
    }

    private val lyricsCache = mutableMapOf<String, List<LyricLine>>()

    private fun refreshLyrics() {
        val track = _state.value.current ?: run {
            _state.update { it.copy(lyrics = emptyList()) }
            return
        }
        lyricsCache[track.id]?.let { cached ->
            _state.update { it.copy(lyrics = cached) }
            return
        }
        if (track.lyricsLrc.isNotBlank()) {
            val lines = runCatching { CoreBridge.parseLyrics(track.lyricsLrc) }
                .getOrDefault(emptyList())
            lyricsCache[track.id] = lines
            _state.update { it.copy(lyrics = lines) }
            return
        }
        _state.update { it.copy(lyrics = emptyList()) }
        viewModelScope.launch {
            val lrc = withContext(Dispatchers.IO) {
                runCatching { fetchLrclib(track) }.getOrNull()
            }
            if (!lrc.isNullOrBlank() && _state.value.current?.id == track.id) {
                val lines = runCatching { CoreBridge.parseLyrics(lrc) }
                    .getOrDefault(emptyList())
                lyricsCache[track.id] = lines
                _state.update { it.copy(lyrics = lines) }
            }
        }
    }

    /** LRCLIB public API, no key required. */
    private fun fetchLrclib(track: Track): String? {
        val settings = _state.value.library.settings
        fun enc(v: String) = URLEncoder.encode(v, "UTF-8")
        val durSec = (track.durationMs / 1000).takeIf { it > 0 }
        val getUrl = URL(
            "https://lrclib.net/api/get?artist_name=${enc(track.artist)}" +
                "&track_name=${enc(track.title)}" +
                (if (durSec != null) "&duration=$durSec" else ""),
        )
        val getConn = openConn(settings, getUrl)
        if (getConn.responseCode in 200..299) {
            val obj = JSONObject(getConn.inputStream.bufferedReader().readText())
            obj.optString("syncedLyrics").takeIf { it.isNotBlank() }?.let { return it }
            obj.optString("plainLyrics").takeIf { it.isNotBlank() }?.let { plain ->
                return plain.lines().joinToString("\n") { "[00:00.00]$it" }
            }
        }
        val searchUrl = URL(
            "https://lrclib.net/api/search?artist_name=${enc(track.artist)}" +
                "&track_name=${enc(track.title)}",
        )
        val searchConn = openConn(settings, searchUrl)
        if (searchConn.responseCode !in 200..299) return null
        val arr = org.json.JSONArray(searchConn.inputStream.bufferedReader().readText())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            o.optString("syncedLyrics").takeIf { it.isNotBlank() }?.let { return it }
        }
        return null
    }

    // ---- Library ----

    fun toggleFavorite(trackId: String) {
        _state.update { s ->
            val favs = s.library.favorites
            s.copy(
                library = s.library.copy(
                    favorites = if (trackId in favs) favs - trackId else listOf(trackId) + favs,
                ),
            )
        }
        persist()
    }

    private fun addHistory(trackId: String) {
        _state.update { s ->
            s.copy(
                library = s.library.copy(
                    history = (listOf(trackId) + s.library.history.filter { it != trackId }).take(50),
                ),
            )
        }
        persist()
    }

    fun createPlaylist(name: String) {
        if (name.isBlank()) return
        _state.update { s ->
            if (s.library.playlists.any { it.name == name }) s
            else s.copy(library = s.library.copy(playlists = s.library.playlists + Playlist(name)))
        }
        persist()
    }

    fun deletePlaylist(name: String) {
        _state.update { s ->
            s.copy(library = s.library.copy(playlists = s.library.playlists.filter { it.name != name }))
        }
        persist()
    }

    fun addToPlaylist(name: String, trackId: String) {
        _state.update { s ->
            s.copy(
                library = s.library.copy(
                    playlists = s.library.playlists.map {
                        if (it.name == name && trackId !in it.trackIds) {
                            it.copy(trackIds = it.trackIds + trackId)
                        } else it
                    },
                ),
            )
        }
        persist()
        _state.update { it.copy(message = "Ditambah ke playlist $name") }
    }

    fun removeFromPlaylist(name: String, trackId: String) {
        _state.update { s ->
            s.copy(
                library = s.library.copy(
                    playlists = s.library.playlists.map {
                        if (it.name == name) it.copy(trackIds = it.trackIds - trackId) else it
                    },
                ),
            )
        }
        persist()
    }

    fun updateSettings(settings: AppSettings) {
        val old = _state.value.library.settings
        _state.update { it.copy(library = it.library.copy(settings = settings)) }
        persist()
        if (settings.playbackSpeed != old.playbackSpeed) {
            controller?.setPlaybackSpeed(settings.playbackSpeed)
        }
        if (settings.skipSilence != old.skipSilence) applySkipSilence(settings.skipSilence)
    }

    fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        controller?.setPlaybackSpeed(clamped)
        updateSettings(_state.value.library.settings.copy(playbackSpeed = clamped))
    }

    private fun applySkipSilence(enabled: Boolean) {
        val c = controller ?: return
        runCatching {
            c.sendCustomCommand(
                SessionCommand(PlaybackService.ACTION_SKIP_SILENCE, Bundle.EMPTY),
                Bundle().apply { putBoolean(PlaybackService.KEY_ENABLED, enabled) },
            )
        }
    }

    private var sleepJob: kotlinx.coroutines.Job? = null

    fun setSleepTimer(minutes: Int) {
        sleepJob?.cancel()
        _state.update { it.copy(sleepTimerMin = minutes) }
        if (minutes <= 0) return
        sleepJob = viewModelScope.launch {
            delay(minutes * 60_000L)
            controller?.pause()
            _state.update {
                it.copy(sleepTimerMin = 0, message = "Sleep timer: playback dijeda.")
            }
        }
    }

    // ---- Crossfade (volume ramp on the single Media3 player) ----

    private var crossfadingFor: String? = null

    private fun maybeCrossfade(c: MediaController) {
        val s = _state.value
        val fadeSec = s.library.settings.crossfadeSec
        val track = s.current ?: return
        if (fadeSec <= 0 || !s.isPlaying || s.repeat == "one") return
        val duration = s.durationMs
        if (duration <= 0) return
        val remaining = duration - s.positionMs
        val hasNext = s.currentIndex < s.queue.lastIndex || s.repeat == "all"
        if (!hasNext || remaining > fadeSec * 1000L || remaining <= 0) return
        if (crossfadingFor == track.id) return
        crossfadingFor = track.id
        viewModelScope.launch {
            val steps = 20
            val stepMs = (remaining / steps).coerceAtLeast(50)
            for (i in 1..steps) {
                c.volume = 1f - i.toFloat() / steps
                delay(stepMs)
            }
            next()
            delay(300)
            for (i in 1..steps) {
                c.volume = i.toFloat() / steps
                delay(stepMs)
            }
            c.volume = 1f
            crossfadingFor = null
        }
    }

    // ---- Downloads & local files ----

    fun downloadTrack(track: Track) {
        if (!track.playable || track.streamUrl.startsWith("/")) {
            _state.update { it.copy(message = "Trek ini tidak punya stream untuk diunduh.") }
            return
        }
        if (_state.value.library.downloads.any { it.id == track.id }) {
            _state.update { it.copy(message = "Sudah terunduh.") }
            return
        }
        _state.update { it.copy(downloading = it.downloading + track.id) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val app = getApplication<Application>()
                    val dir = File(app.filesDir, "downloads").apply { mkdirs() }
                    val ext = track.streamUrl.substringBefore('?')
                        .substringAfterLast('.', "mp3").take(5)
                    val out = File(dir, "${track.id}.$ext")
                    val conn = openConn(_state.value.library.settings, URL(track.streamUrl))
                    if (conn.responseCode !in 200..299) {
                        throw IllegalStateException("HTTP ${conn.responseCode}")
                    }
                    conn.inputStream.use { input ->
                        out.outputStream().use { input.copyTo(it) }
                    }
                    track.copy(streamUrl = out.absolutePath)
                }
            }
            _state.update { it.copy(downloading = it.downloading - track.id) }
            result.onSuccess { downloaded ->
                _state.update { s ->
                    s.copy(
                        library = s.library.copy(
                            downloads = listOf(downloaded) + s.library.downloads,
                        ),
                        message = "Terunduh: ${track.title}",
                    )
                }
                persist()
            }.onFailure { e ->
                _state.update { it.copy(message = "Unduhan gagal: ${e.message}") }
            }
        }
    }

    fun deleteDownload(trackId: String) {
        val target = _state.value.library.downloads.firstOrNull { it.id == trackId }
        target?.let { runCatching { File(it.streamUrl).delete() } }
        _state.update { s ->
            s.copy(library = s.library.copy(downloads = s.library.downloads.filter { it.id != trackId }))
        }
        persist()
    }

    fun importLocalFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val imported = withContext(Dispatchers.IO) {
                val app = getApplication<Application>()
                val dir = File(app.filesDir, "local").apply { mkdirs() }
                uris.mapNotNull { uri ->
                    runCatching {
                        var name = "audio"
                        app.contentResolver.query(uri, null, null, null, null)?.use { cur ->
                            val idx = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (idx >= 0 && cur.moveToFirst()) name = cur.getString(idx) ?: name
                        }
                        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
                        val out = File(dir, "${System.currentTimeMillis()}-$safe")
                        app.contentResolver.openInputStream(uri)?.use { input ->
                            out.outputStream().use { input.copyTo(it) }
                        } ?: return@runCatching null
                        val retriever = MediaMetadataRetriever()
                        var title = name.substringBeforeLast('.')
                        var artist = "File lokal"
                        var album = ""
                        var duration = 0L
                        runCatching {
                            retriever.setDataSource(out.absolutePath)
                            title = retriever.extractMetadata(
                                MediaMetadataRetriever.METADATA_KEY_TITLE,
                            )?.takeIf { it.isNotBlank() } ?: title
                            artist = retriever.extractMetadata(
                                MediaMetadataRetriever.METADATA_KEY_ARTIST,
                            )?.takeIf { it.isNotBlank() } ?: artist
                            album = retriever.extractMetadata(
                                MediaMetadataRetriever.METADATA_KEY_ALBUM,
                            ) ?: ""
                            duration = retriever.extractMetadata(
                                MediaMetadataRetriever.METADATA_KEY_DURATION,
                            )?.toLongOrNull() ?: 0L
                        }
                        retriever.release()
                        Track(
                            id = "local-${out.name}",
                            title = title, artist = artist, album = album,
                            durationMs = duration, streamUrl = out.absolutePath,
                        )
                    }.getOrNull()
                }
            }
            if (imported.isNotEmpty()) {
                _state.update { s ->
                    s.copy(
                        library = s.library.copy(localTracks = imported + s.library.localTracks),
                        message = "${imported.size} file lokal diimpor.",
                    )
                }
                persist()
            } else {
                _state.update { it.copy(message = "Tidak ada file yang berhasil diimpor.") }
            }
        }
    }

    fun deleteLocalTrack(trackId: String) {
        val target = _state.value.library.localTracks.firstOrNull { it.id == trackId }
        target?.let { runCatching { File(it.streamUrl).delete() } }
        _state.update { s ->
            s.copy(library = s.library.copy(localTracks = s.library.localTracks.filter { it.id != trackId }))
        }
        persist()
    }

    /** Every track the UI can resolve by id: sample, downloads, local. */
    fun trackById(id: String): Track? =
        SampleCatalog.byId(id)
            ?: _state.value.library.downloads.firstOrNull { it.id == id }
            ?: _state.value.library.localTracks.firstOrNull { it.id == id }

    // ---- Scrobbling ----

    private var scrobbledFor: String? = null

    private fun maybeScrobble() {
        val s = _state.value
        val track = s.current ?: return
        if (!s.isPlaying || scrobbledFor == track.id) return
        val duration = s.durationMs.takeIf { it > 0 } ?: track.durationMs
        if (duration <= 0) return
        val threshold = minOf(duration / 2, 240_000L)
        if (s.positionMs < threshold) return
        scrobbledFor = track.id
        val settings = s.library.settings
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { scrobbleListenBrainz(settings, track) }
            runCatching { scrobbleLastFm(settings, track) }
        }
    }

    private fun scrobbleListenBrainz(settings: AppSettings, track: Track) {
        if (settings.listenBrainzToken.isBlank()) return
        val body = JSONObject()
            .put("listen_type", "single")
            .put(
                "payload",
                org.json.JSONArray().put(
                    JSONObject()
                        .put("listened_at", System.currentTimeMillis() / 1000)
                        .put(
                            "track_metadata",
                            JSONObject()
                                .put("artist_name", track.artist)
                                .put("track_name", track.title)
                                .put("release_name", track.album),
                        ),
                ),
            )
        val conn = openConn(settings, URL("https://api.listenbrainz.org/1/submit-listens")).apply {
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Authorization", "Token ${settings.listenBrainzToken.trim()}")
        }
        conn.outputStream.use { it.write(body.toString().toByteArray()) }
        conn.responseCode
    }

    private fun scrobbleLastFm(settings: AppSettings, track: Track) {
        if (settings.lastFmApiKey.isBlank() || settings.lastFmSecret.isBlank() ||
            settings.lastFmSession.isBlank()
        ) return
        val params = sortedMapOf(
            "method" to "track.scrobble",
            "api_key" to settings.lastFmApiKey.trim(),
            "sk" to settings.lastFmSession.trim(),
            "artist" to track.artist,
            "track" to track.title,
            "album" to track.album,
            "timestamp" to (System.currentTimeMillis() / 1000).toString(),
        )
        val signatureBase = params.entries.joinToString("") { it.key + it.value } +
            settings.lastFmSecret.trim()
        val apiSig = MessageDigest.getInstance("MD5")
            .digest(signatureBase.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val form = (params + ("api_sig" to apiSig) + ("format" to "json"))
            .entries.joinToString("&") {
                "${URLEncoder.encode(it.key, "UTF-8")}=${URLEncoder.encode(it.value, "UTF-8")}"
            }
        val conn = openConn(settings, URL("https://ws.audioscrobbler.com/2.0/")).apply {
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        }
        conn.outputStream.use { it.write(form.toByteArray()) }
        conn.responseCode
    }

    fun clearMessage() = _state.update { it.copy(message = "") }

    // ---- Search ----

    fun search(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        val settings = _state.value.library.settings
        if (settings.searchEndpoint.isBlank() || settings.searchApiKey.isBlank()) {
            val needle = runCatching { CoreBridge.normalize(q) }.getOrDefault(q.lowercase())
            val hits = SampleCatalog.tracks.filter {
                val hay = runCatching { CoreBridge.normalize("${it.title} ${it.artist}") }
                    .getOrDefault("${it.title} ${it.artist}".lowercase())
                needle.split(" ").all { word -> word in hay }
            }
            _state.update {
                it.copy(
                    search = SearchOutcome(
                        tracks = hits,
                        albums = hits.map { t -> t.album }.distinct(),
                        artists = hits.map { t -> t.artist }.distinct(),
                        live = false,
                        message = "Search live belum dikonfigurasi (Settings). " +
                            "Menampilkan katalog sample.",
                    ),
                )
            }
            return
        }
        _state.update { it.copy(searching = true) }
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) { liveSearch(settings, q) }
            _state.update { it.copy(searching = false, search = outcome) }
        }
    }

    private fun liveSearch(settings: AppSettings, query: String): SearchOutcome {
        return try {
            val endpoint = settings.searchEndpoint.trimEnd('/')
            val url = URL("$endpoint/search?key=${settings.searchApiKey}")
            val body = JSONObject()
                .put(
                    "context",
                    JSONObject().put(
                        "client",
                        JSONObject()
                            .put("clientName", "WEB_REMIX")
                            .put("clientVersion", "1.0")
                            .put("hl", "id"),
                    ),
                )
                .put("query", query)
            val conn = openConn(settings, url).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val text = if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().readText()
            } else {
                return SearchOutcome(message = "Search live gagal: HTTP ${conn.responseCode}")
            }
            val parsed = CoreBridge.parseSearch(text)
            if (!parsed.optBoolean("ok")) {
                return SearchOutcome(message = "Respons search tidak bisa diparse core.")
            }
            fun arr(key: String) = parsed.optJSONArray(key)
            val tracks = mutableListOf<Track>()
            arr("tracks")?.let { a ->
                for (i in 0 until a.length()) {
                    val o = a.getJSONObject(i)
                    val artists = o.optJSONArray("artists")
                    tracks += Track(
                        id = o.optString("id"),
                        title = o.optString("title"),
                        artist = if (artists == null) "" else
                            List(artists.length()) { artists.optString(it) }.joinToString(", "),
                        album = o.optString("album"),
                        durationMs = o.optLong("duration_ms"),
                        artworkUrl = o.optString("thumbnail_url").ifBlank { null },
                    )
                }
            }
            fun names(key: String, field: String): List<String> {
                val a = arr(key) ?: return emptyList()
                return List(a.length()) { a.getJSONObject(it).optString(field) }
            }
            SearchOutcome(
                tracks = tracks,
                albums = names("albums", "title"),
                artists = names("artists", "name"),
                live = true,
                message = "Hasil live. Ketuk lagu untuk memutar.",
            )
        } catch (e: Exception) {
            SearchOutcome(message = "Search live gagal: ${e.message}")
        }
    }
}
