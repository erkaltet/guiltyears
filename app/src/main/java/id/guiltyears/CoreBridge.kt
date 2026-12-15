package id.guiltyears

import org.json.JSONArray
import org.json.JSONObject

/**
 * Coarse boundary to the Rust core: one JSON request in, one JSON
 * response out, per batch operation. Implemented by the C++ JNI shim
 * in src/main/cpp, which forwards to the Rust C ABI.
 */
data class LyricLine(val timeMs: Long, val text: String)

object CoreBridge {
    /** Why the native core failed to load, if it did. Shown in UI. */
    val loadError: String?

    init {
        loadError = try {
            System.loadLibrary("guiltyears_jni")
            null
        } catch (e: UnsatisfiedLinkError) {
            e.message ?: "UnsatisfiedLinkError"
        } catch (e: SecurityException) {
            e.message ?: "SecurityException"
        }
    }

    private external fun nativeCall(requestJson: String): String

    fun call(request: JSONObject): JSONObject {
        if (loadError != null) {
            return JSONObject().put("ok", false).put("error", "core load failed: $loadError")
        }
        return JSONObject(nativeCall(request.toString()))
    }

    fun coreVersion(): String =
        if (loadError != null) "unavailable ($loadError)"
        else call(JSONObject().put("op", "version")).optString("version", "unknown")

    fun normalize(text: String): String =
        call(JSONObject().put("op", "normalize").put("text", text))
            .optString("normalized", text)

    /** Stateless queue plan from the Rust core. */
    fun queue(
        items: List<String>,
        baseItems: List<String>,
        current: Int,
        repeat: String,
        shuffled: Boolean,
        action: String,
        index: Int = 0,
        seed: Long = 42,
    ): JSONObject = call(
        JSONObject()
            .put("op", "queue")
            .put("items", JSONArray(items))
            .put("base_items", JSONArray(baseItems))
            .put("current", current)
            .put("repeat", repeat)
            .put("shuffled", shuffled)
            .put("action", action)
            .put("index", index)
            .put("seed", seed),
    )

    fun parseLyrics(lrc: String): List<LyricLine> {
        val lines = call(JSONObject().put("op", "parse_lyrics").put("text", lrc))
            .optJSONArray("lines") ?: return emptyList()
        return List(lines.length()) {
            val o = lines.getJSONObject(it)
            LyricLine(o.optLong("time_ms"), o.optString("text"))
        }
    }

    fun parseSearch(json: String): JSONObject =
        call(JSONObject().put("op", "parse_search").put("json", json))
}
