# Android shell

Kotlin/Compose UI + Media3 playback service, thin by design. All
logic lives in the Rust core (`../core`); the shell crosses one
coarse JSON boundary (`CoreBridge` -> C++ JNI shim -> Rust C ABI).

## Status: debug APK builds; full UI, playback wiring, library

The app has Home/Search/Library/Settings, mini-player, Now Playing
with queue and synced lyrics, local playlists/favorites/history
(JSON file store), and Media3 playback through `PlaybackService`
controlled by a `MediaController`. The queue order comes from the
Rust core queue plan FFI. Catalog content is sample data (labeled
in-app) until live search is configured in Settings with the user's
own endpoint + API key; live search results parse through the core
but streams are not wired yet.

Verified 2026-12-15: `./gradlew :app:assembleDebug` succeeds,
producing a 14 MB `app-debug.apk` (package `id.guiltyears`,
minSdk 26, targetSdk 35) with `libguiltyears_core.so` +
`libguiltyears_jni.so` for arm64-v8a, armeabi-v7a, and x86_64.
Toolchain used: JDK 21, Gradle 8.9, AGP 8.7.3, Kotlin 2.0.21,
compileSdk/build-tools 35, NDK 27.2.12479018 (r27c), CMake 3.22.1.
The APK has not been installed or run on a device/emulator yet.

## To build

1. Build the Rust core per ABI (the `.so` files are git-ignored
   build artifacts):

   ```sh
   rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
   ANDROID_NDK_HOME=/path/to/ndk/27.2.12479018 sh scripts/build-core.sh
   ```

   The script builds with `-Wl,-soname,libguiltyears_core.so` and
   verifies the SONAME with readelf. This is load-bearing: a Rust
   cdylib has no SONAME by default, so without it the JNI shim's
   DT_NEEDED records the absolute build-machine path of the core
   `.so`, and `loadLibrary` fails on device ("Rust core:
   unavailable") even though the APK builds. `core/.cargo/config.toml`
   also sets the SONAME for Android targets, and CMake declares
   `IMPORTED_SONAME` as a second line of defense.

2. With an Android SDK (platform 35, build-tools 35.0.0,
   NDK 27.2.12479018, CMake 3.22.1) and `local.properties`
   pointing at it (or `ANDROID_HOME` set):

   ```sh
   ./gradlew :app:assembleDebug
   # APK: app/build/outputs/apk/debug/app-debug.apk
   ```

## Optimization notes

R8 + resource shrinking on release, per-ABI splits instead of a fat
APK, baseline profiles and lazy feature modules to be added when the
UI grows. Heavy optional modules (ML automix, extra codecs) ship on
demand, not in the base APK.
