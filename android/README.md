# Android shell

Kotlin/Compose UI + Media3 playback service, thin by design. All
logic lives in the Rust core (`../core`); the shell crosses one
coarse JSON boundary (`CoreBridge` -> C++ JNI shim -> Rust C ABI).

## Status: debug APK builds, not yet run on a device

Verified 2026-12-15: `./gradlew :app:assembleDebug` succeeds,
producing a 14 MB `app-debug.apk` (package `id.guiltyears`,
minSdk 26, targetSdk 35) with `libguiltyears_core.so` +
`libguiltyears_jni.so` for arm64-v8a, armeabi-v7a, and x86_64.
Toolchain used: JDK 21, Gradle 8.9, AGP 8.7.3, Kotlin 2.0.21,
compileSdk/build-tools 35, NDK 27.2.12479018 (r27c), CMake 3.22.1.
The APK has not been installed or run on a device/emulator yet.

## To build

1. Build the Rust core per ABI and copy the libraries in
   (the `.so` files are git-ignored build artifacts):

   ```sh
   rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
   # point each target's linker at the NDK clang for API 26, e.g.
   # CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER=$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang
   cargo build --release --target aarch64-linux-android --manifest-path ../core/Cargo.toml
   mkdir -p app/src/main/jniLibs/arm64-v8a
   cp ../core/target/aarch64-linux-android/release/libguiltyears_core.so \
      app/src/main/jniLibs/arm64-v8a/
   # repeat for armeabi-v7a (armv7-linux-androideabi) / x86_64
   ```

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
