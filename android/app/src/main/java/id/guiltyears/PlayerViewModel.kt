package id.guiltyears

import android.app.Application
import android.content.ComponentName
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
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
import java.net.HttpURLConnection
import java.net.URL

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
                        isPlaying = c.isPlaying,
                    )
                }
            }
        }
    }

    override fun onCleared() {
        controller?.release()
        super.onCleared()
    }

    private fun persist() = store.save(_state.value.library)

    fun playTracks(tracks: List<Track>, startIndex: Int) {
        val playable = tracks.filter { it.playable }
        if (playable.isEmpty()) {
            _state.update { it.copy(message = "Lagu ini belum punya stream yang bisa diputar.") }
            return
        }
        val start = startIndex.coerceIn(0, playable.lastIndex)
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
        refreshLyrics()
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

    private fun refreshLyrics() {
        val track = _state.value.current
        val lines = if (track == null || track.lyricsLrc.isBlank()) emptyList()
        else runCatching { CoreBridge.parseLyrics(track.lyricsLrc) }.getOrDefault(emptyList())
        _state.update { it.copy(lyrics = lines) }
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
        _state.update { it.copy(library = it.library.copy(settings = settings)) }
        persist()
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
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 15_000
                readTimeout = 15_000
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
                message = "Hasil live. Stream belum tersambung, lagu belum bisa diputar.",
            )
        } catch (e: Exception) {
            SearchOutcome(message = "Search live gagal: ${e.message}")
        }
    }
}
