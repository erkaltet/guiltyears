package id.guiltyears

import org.json.JSONObject

/**
 * Coarse boundary to the Rust core: one JSON request in, one JSON
 * response out, per batch operation. Implemented by the C++ JNI shim
 * in src/main/cpp, which forwards to the Rust C ABI.
 */
object CoreBridge {
    init {
        System.loadLibrary("guiltyears_jni")
    }

    private external fun nativeCall(requestJson: String): String

    fun call(request: JSONObject): JSONObject = JSONObject(nativeCall(request.toString()))

    fun coreVersion(): String =
        call(JSONObject().put("op", "version")).optString("version", "unknown")

    fun normalize(text: String): String =
        call(JSONObject().put("op", "normalize").put("text", text))
            .optString("normalized", text)
}
