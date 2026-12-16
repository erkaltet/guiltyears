// JNI shim: forwards one JSON string to the Rust core C ABI.
//
// Strings cross as real UTF-8, converted from/to UTF-16 here.
// GetStringUTFChars/NewStringUTF speak *modified* UTF-8, which
// encodes supplementary characters (emoji in titles and lyrics) as
// surrogate pairs the Rust side rightly rejects as invalid UTF-8 —
// every such request used to fail over to the Kotlin fallback.
#include <jni.h>
#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <string>

extern "C" {
char* guiltyears_call(const char* request);
void guiltyears_free(char* ptr);
}

namespace {

std::string toUtf8(const jchar* chars, jsize length) {
    std::string out;
    out.reserve(static_cast<size_t>(length) * 2);
    for (jsize i = 0; i < length; i++) {
        uint32_t cp = chars[i];
        if (cp >= 0xD800 && cp <= 0xDBFF && i + 1 < length) {
            uint32_t low = chars[i + 1];
            if (low >= 0xDC00 && low <= 0xDFFF) {
                cp = 0x10000 + ((cp - 0xD800) << 10) + (low - 0xDC00);
                i++;
            }
        }
        if (cp < 0x80) {
            out.push_back(static_cast<char>(cp));
        } else if (cp < 0x800) {
            out.push_back(static_cast<char>(0xC0 | (cp >> 6)));
            out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
        } else if (cp < 0x10000) {
            out.push_back(static_cast<char>(0xE0 | (cp >> 12)));
            out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
        } else {
            out.push_back(static_cast<char>(0xF0 | (cp >> 18)));
            out.push_back(static_cast<char>(0x80 | ((cp >> 12) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
        }
    }
    return out;
}

jstring fromUtf8(JNIEnv* env, const char* text) {
    std::u16string out;
    const auto* p = reinterpret_cast<const unsigned char*>(text);
    while (*p != 0) {
        uint32_t cp;
        if (*p < 0x80) {
            cp = *p++;
        } else if ((*p & 0xE0) == 0xC0 && (p[1] & 0xC0) == 0x80) {
            cp = ((*p & 0x1F) << 6) | (p[1] & 0x3F);
            p += 2;
        } else if ((*p & 0xF0) == 0xE0 && (p[1] & 0xC0) == 0x80 && (p[2] & 0xC0) == 0x80) {
            cp = ((*p & 0x0F) << 12) | ((p[1] & 0x3F) << 6) | (p[2] & 0x3F);
            p += 3;
        } else if ((*p & 0xF8) == 0xF0 && (p[1] & 0xC0) == 0x80 &&
                   (p[2] & 0xC0) == 0x80 && (p[3] & 0xC0) == 0x80) {
            cp = ((*p & 0x07) << 18) | ((p[1] & 0x3F) << 12) |
                 ((p[2] & 0x3F) << 6) | (p[3] & 0x3F);
            p += 4;
        } else {
            // Not valid UTF-8; the core only emits serde_json output,
            // so this is a belt-and-braces replacement, not a path
            // real responses take.
            cp = 0xFFFD;
            p++;
        }
        if (cp < 0x10000) {
            out.push_back(static_cast<char16_t>(cp));
        } else {
            cp -= 0x10000;
            out.push_back(static_cast<char16_t>(0xD800 + (cp >> 10)));
            out.push_back(static_cast<char16_t>(0xDC00 + (cp & 0x3FF)));
        }
    }
    return env->NewString(reinterpret_cast<const jchar*>(out.data()),
                          static_cast<jsize>(out.size()));
}

}  // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_id_guiltyears_CoreBridge_nativeCall(JNIEnv* env, jobject /*thiz*/,
                                         jstring request) {
    if (request == nullptr) {
        return fromUtf8(env, "{\"ok\":false,\"error\":\"null request\"}");
    }
    const jsize length = env->GetStringLength(request);
    const jchar* chars = env->GetStringChars(request, nullptr);
    if (chars == nullptr) {
        return fromUtf8(env, "{\"ok\":false,\"error\":\"oom\"}");
    }
    std::string utf8 = toUtf8(chars, length);
    env->ReleaseStringChars(request, chars);
    char* response = guiltyears_call(utf8.c_str());
    if (response == nullptr) {
        return fromUtf8(env, "{\"ok\":false,\"error\":\"core failure\"}");
    }
    jstring result = fromUtf8(env, response);
    guiltyears_free(response);
    return result;
}
