# GuiltyEars

Android music player (`id.guiltyears`) with a horned-headphones identity:
headphones for the ears, devil horns and tail for the guilt, magenta for Mommy.

YouTube works anonymously out of the box: search, browse, and streaming use
an anonymously minted visitor session, with no Google sign-in and no manual
endpoint/API-key configuration. Google sign-in is optional, for
personalization only.

## Rust core

`core/` is the GuiltyEars Rust core (text, queue, lyrics, InnerTube search
parsing, cache, scrobble, transition, audio helpers behind a JSON FFI).
Prebuilt `libguiltyears_core.so` per ABI ships in
`app/src/main/jniLibs/<abi>/`, bridged by `id.guiltyears.CoreBridge`
(`app/src/main/cpp/guiltyears_jni_bridge.cpp`). Queue shuffle, LRC lyrics parsing and InnerTube search-page parsing run
through it, each with the Kotlin path as fallback.

## Build

- JDK 21, Android SDK platform 37.0 (and 36 for shared modules), NDK r27.
- Slim installable build (R8 + resource shrinking, debug-signed):
  `./gradlew :app:assembleProdBenchmark`
- Per-ABI APKs land in `app/build/outputs/apk/prod/benchmark/`;
  arm64-v8a is the one for most current phones.
- Debug build: `./gradlew :app:assembleProdDebug`

