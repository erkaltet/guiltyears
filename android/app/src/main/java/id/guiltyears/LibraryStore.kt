package id.guiltyears

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Tiny local JSON store: favorites, history, playlists, settings. */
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
                settings = AppSettings(
                    wifiQuality = s.optString("wifiQuality", "Tinggi"),
                    mobileQuality = s.optString("mobileQuality", "Sedang"),
                    crossfadeSec = s.optInt("crossfadeSec", 0),
                    accent = s.optString("accent", "Magenta"),
                    searchEndpoint = s.optString("searchEndpoint", ""),
                    searchApiKey = s.optString("searchApiKey", ""),
                ),
            )
        }.getOrDefault(LibraryData())
    }

    fun save(data: LibraryData) {
        val root = JSONObject()
            .put("favorites", JSONArray(data.favorites))
            .put("history", JSONArray(data.history))
            .put(
                "playlists",
                JSONArray(data.playlists.map {
                    JSONObject().put("name", it.name).put("trackIds", JSONArray(it.trackIds))
                }),
            )
            .put(
                "settings",
                JSONObject()
                    .put("wifiQuality", data.settings.wifiQuality)
                    .put("mobileQuality", data.settings.mobileQuality)
                    .put("crossfadeSec", data.settings.crossfadeSec)
                    .put("accent", data.settings.accent)
                    .put("searchEndpoint", data.settings.searchEndpoint)
                    .put("searchApiKey", data.settings.searchApiKey),
            )
        runCatching { file.writeText(root.toString()) }
    }
}
