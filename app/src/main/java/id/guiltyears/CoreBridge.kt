package id.guiltyears

import org.json.JSONArray
import org.json.JSONObject

/**
 * Coarse boundary to the GuiltyEars Rust core: one JSON request in,
 * one JSON response out, per batch operation. Implemented by the
 * C++ JNI shim in src/main/cpp, which forwards to the Rust C ABI.
 *
 * Every call is failure-isolated: a core that did not load, a native
 * error, or a malformed response comes back as `{"ok":false}` (or
 * null from the typed helpers), never as a crash. Callers fall back
 * to their Kotlin path on anything but a validated ok result —
 * playback must not depend on the native library.
 */
object CoreBridge {
    /** Why the native core failed to load, if it did. */
    val loadError: String?

    init {
        loadError = try {
            System.loadLibrary("guiltyears_jni")
            null
        } catch (e: Throwable) {
            android.util.Log.w("GuiltyEars", "Rust core native library unavailable", e)
            e.message ?: e.javaClass.simpleName
        }
    }

    private external fun nativeCall(requestJson: String): String

    /** One batch op. Never throws; failure is `{"ok":false,...}`. */
    fun call(request: JSONObject): JSONObject {
        if (loadError != null) {
            return JSONObject().put("ok", false).put("error", "core load failed: $loadError")
        }
        return runCatching { JSONObject(nativeCall(request.toString())) }
            .getOrElse { JSONObject().put("ok", false).put("error", it.message ?: "core call failed") }
    }

    private fun okCall(request: JSONObject): JSONObject? =
        call(request).takeIf { it.optBoolean("ok") }

    fun coreVersion(): String =
        okCall(JSONObject().put("op", "version"))?.optString("version")
            ?.takeIf { it.isNotBlank() }
            ?: "unavailable (${loadError ?: "core error"})"

    fun normalize(text: String): String =
        okCall(JSONObject().put("op", "normalize").put("text", text))
            ?.optString("normalized")?.takeIf { it.isNotEmpty() }
            ?: text

    /**
     * A shuffled permutation of [indices] from the Rust queue engine,
     * or null when the core could not produce a valid permutation —
     * the caller then shuffles in Kotlin exactly as before.
     *
     * The queue op pins its current track, so a dummy pinned entry
     * leads the list and every real index is movable.
     */
    fun shuffleIndices(indices: List<Int>, seed: Long): List<Int>? {
        if (indices.size < 2) return indices
        val items = JSONArray().put(PIN)
        indices.forEach { items.put(it.toString()) }
        val response = okCall(
            JSONObject()
                .put("op", "queue")
                .put("items", items)
                .put("base_items", items)
                .put("current", 0)
                .put("repeat", "off")
                .put("shuffled", false)
                .put("action", "shuffle")
                .put("seed", seed),
        ) ?: return null
        val shuffled = response.optJSONArray("items") ?: return null
        if (shuffled.length() != indices.size + 1) return null
        if (shuffled.optString(0) != PIN) return null
        val result = (1 until shuffled.length()).map {
            shuffled.optString(it).toIntOrNull() ?: return null
        }
        // A permutation of exactly the input, or it is not used.
        if (result.sorted() != indices.sorted()) return null
        return result
    }

    /**
     * Raw parse_lyrics response (`lines` with time_ms/text/singer/
     * alignment_end/words), or null on any core failure. Mapping and
     * validation live in [RustCore].
     */
    fun parseLyrics(lrc: String): JSONObject? =
        okCall(JSONObject().put("op", "parse_lyrics").put("text", lrc))

    /**
     * Raw parse_search response (`rows` + `continuation`) for one
     * InnerTube search response, or null on any core failure.
     */
    fun parseSearch(json: String, includeVideos: Boolean): JSONObject? =
        okCall(
            JSONObject()
                .put("op", "parse_search")
                .put("json", json)
                .put("include_videos", includeVideos),
        )

    private const val PIN = "__guiltyears_pin__"
}
