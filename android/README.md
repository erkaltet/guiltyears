# Android shell

Kotlin/Compose UI + Media3 playback service, thin by design. All
logic lives in the Rust core (`../core`); the shell crosses one
coarse JSON boundary (`CoreBridge` -> C++ JNI shim -> Rust C ABI).

## Status: structure complete, build NOT yet verified

The machine this was written on has no Android SDK/NDK and no Gradle,
so no APK has been built or run yet. Do not claim otherwise.

## To build (once SDK/NDK exist)

1. Build the Rust core per ABI and copy the libraries in:

   ```sh
   rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
   # with an NDK clang linker configured per target:
   cargo build --release --target aarch64-linux-android --manifest-path ../core/Cargo.toml
   mkdir -p app/src/main/jniLibs/arm64-v8a
   cp ../core/target/aarch64-linux-android/release/libguiltyears_core.so \
      app/src/main/jniLibs/arm64-v8a/
   # repeat for armeabi-v7a / x86_64
   ```

2. Generate the Gradle wrapper jar once (`gradle wrapper` with a
   local Gradle 8.9), then:

   ```sh
   ./gradlew :app:assembleDebug
   ```

## Optimization notes

R8 + resource shrinking on release, per-ABI splits instead of a fat
APK, baseline profiles and lazy feature modules to be added when the
UI grows. Heavy optional modules (ML automix, extra codecs) ship on
demand, not in the base APK.
