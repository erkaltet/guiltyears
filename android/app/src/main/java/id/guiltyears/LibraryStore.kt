package id.guiltyears

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Tiny local JSON store: favorites, history, playlists, settings,
 *  downloaded tracks and imported local tracks. */
class LibraryStore(context: Context) {
    private val file = File(context.filesDir, "library.json")

    fun load(): LibraryData {
        if (!file.exists()) return LibraryData()
        return runCatching {
            val root = JSONObject(file.readText())
            fun strings(key: String): List<String> {
                val arr = root.optJSONArray(key) ?: return emptyList()
                return List(arr.length()) { arr.optString(it) }
            }
            fun tracks(key: String): List<Track> {
                val arr = root.optJSONArray(key) ?: return emptyList()
                return List(arr.length()) { i ->
                    val o = arr.optJSONObject(i) ?: JSONObject()
                    Track(
                        id = o.optString("id"),
                        title = o.optString("title"),
                        artist = o.optString("artist"),
                        album = o.optString("album"),
                        durationMs = o.optLong("durationMs"),
                        streamUrl = o.optString("streamUrl"),
                        artworkUrl = o.optString("artworkUrl").ifBlank { null },
                        sample = o.optBoolean("sample"),
                        lyricsLrc = o.optString("lyricsLrc"),
                    )
                }.filter { it.id.isNotBlank() }
            }
            val playlists = mutableListOf<Playlist>()
            val pl = root.optJSONArray("playlists")
            if (pl != null) {
                for (i in 0 until pl.length()) {
                    val o = pl.optJSONObject(i) ?: continue
                    val ids = o.optJSONArray("trackIds")
                    playlists += Playlist(
                        name = o.optString("name"),
                        trackIds = if (ids == null) emptyList()
                        else List(ids.length()) { ids.optString(it) },
                    )
                }
            }
            val s = root.optJSONObject("settings") ?: JSONObject()
            LibraryData(
                favorites = strings("favorites"),
                history = strings("history"),
                playlists = playlists,
                downloads = tracks("downloads"),
                localTracks = tracks("localTracks"),
                settings = AppSettings(
                    wifiQuality = s.optString("wifiQuality", "Tinggi"),
                    mobileQuality = s.optString("mobileQuality", "Sedang"),
                    crossfadeSec = s.optInt("crossfadeSec", 0),
                    accent = s.optString("accent", "Magenta"),
                    searchEndpoint = s.optString("searchEndpoint", ""),
                    searchApiKey = s.optString("searchApiKey", ""),
                    animatedCanvas = s.optBoolean("animatedCanvas", true),
                    artworkTheme = s.optBoolean("artworkTheme", true),
                    skipSilence = s.optBoolean("skipSilence", false),
                    playbackSpeed = s.optDouble("playbackSpeed", 1.0).toFloat(),
                    proxyType = s.optString("proxyType", "Off"),
                    proxyHost = s.optString("proxyHost", ""),
                    proxyPort = s.optString("proxyPort", ""),
                    listenBrainzToken = s.optString("listenBrainzToken", ""),
                    lastFmApiKey = s.optString("lastFmApiKey", ""),
                    lastFmSecret = s.optString("lastFmSecret", ""),
                    lastFmSession = s.optString("lastFmSession", ""),
                    googleAccount = s.optString("googleAccount", ""),
                    spotifyAccount = s.optString("spotifyAccount", ""),
                    discordAccount = s.optString("discordAccount", ""),
                    losslessSource = s.optString("losslessSource", ""),
                ),
            )
        }.getOrDefault(LibraryData())
    }

    fun save(data: LibraryData) {
        fun trackJson(t: Track) = JSONObject()
            .put("id", t.id).put("title", t.title).put("artist", t.artist)
            .put("album", t.album).put("durationMs", t.durationMs)
            .put("streamUrl", t.streamUrl).put("artworkUrl", t.artworkUrl ?: "")
            .put("sample", t.sample).put("lyricsLrc", t.lyricsLrc)
        val st = data.settings
        val root = JSONObject()
            .put("favorites", JSONArray(data.favorites))
            .put("history", JSONArray(data.history))
            .put(
                "playlists",
                JSONArray(data.playlists.map {
                    JSONObject().put("name", it.name).put("trackIds", JSONArray(it.trackIds))
                }),
            )
            .put("downloads", JSONArray(data.downloads.map { trackJson(it) }))
            .put("localTracks", JSONArray(data.localTracks.map { trackJson(it) }))
            .put(
                "settings",
                JSONObject()
                    .put("wifiQuality", st.wifiQuality)
                    .put("mobileQuality", st.mobileQuality)
                    .put("crossfadeSec", st.crossfadeSec)
                    .put("accent", st.accent)
                    .put("searchEndpoint", st.searchEndpoint)
                    .put("searchApiKey", st.searchApiKey)
                    .put("animatedCanvas", st.animatedCanvas)
                    .put("artworkTheme", st.artworkTheme)
                    .put("skipSilence", st.skipSilence)
                    .put("playbackSpeed", st.playbackSpeed.toDouble())
                    .put("proxyType", st.proxyType)
                    .put("proxyHost", st.proxyHost)
                    .put("proxyPort", st.proxyPort)
                    .put("listenBrainzToken", st.listenBrainzToken)
                    .put("lastFmApiKey", st.lastFmApiKey)
                    .put("lastFmSecret", st.lastFmSecret)
                    .put("lastFmSession", st.lastFmSession)
                    .put("googleAccount", st.googleAccount)
                    .put("spotifyAccount", st.spotifyAccount)
                    .put("discordAccount", st.discordAccount)
                    .put("losslessSource", st.losslessSource),
            )
        runCatching { file.writeText(root.toString()) }
    }
}
