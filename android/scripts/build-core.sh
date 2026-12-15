#!/bin/sh
# Build the Rust core for all Android ABIs and copy the .so files
# into app/src/main/jniLibs. Requires ANDROID_NDK_HOME (or NDK_HOME)
# pointing at NDK r27c and the rustup Android targets installed.
set -eu
cd "$(dirname "$0")/../.."
NDK="${ANDROID_NDK_HOME:-${NDK_HOME:?set ANDROID_NDK_HOME to the NDK path}}"
BIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
build() {
    target="$1"; abi="$2"; clang="$3"
    linker_var="CARGO_TARGET_$(echo "$target" | tr 'a-z-' 'A-Z_')_LINKER"
    env "$linker_var=$BIN/$clang" \
        RUSTFLAGS="-C link-arg=-Wl,-soname,libguiltyears_core.so" \
        cargo build --release --target "$target" --manifest-path core/Cargo.toml
    mkdir -p "android/app/src/main/jniLibs/$abi"
    cp "core/target/$target/release/libguiltyears_core.so" \
       "android/app/src/main/jniLibs/$abi/"
    # Fail loudly if the SONAME is missing; without it the APK breaks
    # on device even though it builds fine here.
    if ! readelf -d "android/app/src/main/jniLibs/$abi/libguiltyears_core.so" \
            | grep -q "SONAME.*\[libguiltyears_core.so\]"; then
        echo "ERROR: libguiltyears_core.so ($abi) has no SONAME" >&2
        exit 1
    fi
}
build aarch64-linux-android arm64-v8a aarch64-linux-android26-clang
build armv7-linux-androideabi armeabi-v7a armv7a-linux-androideabi26-clang
build x86_64-linux-android x86_64 x86_64-linux-android26-clang
echo "core built for arm64-v8a, armeabi-v7a, x86_64 (SONAME verified)"
