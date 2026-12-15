// JNI shim: forwards one JSON string to the Rust core C ABI.
#include <jni.h>
#include <cstdlib>
#include <cstring>

extern "C" {
char* guiltyears_call(const char* request);
void guiltyears_free(char* ptr);
}

extern "C" JNIEXPORT jstring JNICALL
Java_id_guiltyears_CoreBridge_nativeCall(JNIEnv* env, jobject /*thiz*/,
                                         jstring request) {
    const char* utf = env->GetStringUTFChars(request, nullptr);
    if (utf == nullptr) {
        return env->NewStringUTF("{\"ok\":false,\"error\":\"oom\"}");
    }
    char* response = guiltyears_call(utf);
    env->ReleaseStringUTFChars(request, utf);
    if (response == nullptr) {
        return env->NewStringUTF("{\"ok\":false,\"error\":\"core failure\"}");
    }
    jstring result = env->NewStringUTF(response);
    guiltyears_free(response);
    return result;
}
