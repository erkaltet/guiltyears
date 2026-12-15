cmake_minimum_required(VERSION 3.22.1)
project(guiltyears_jni)

# The Rust core is built per ABI before the Android build and placed
# in src/main/jniLibs/<abi>/libguiltyears_core.so (see android/README).
add_library(guiltyears_core SHARED IMPORTED)
set_target_properties(guiltyears_core PROPERTIES
    IMPORTED_LOCATION
    ${CMAKE_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libguiltyears_core.so
    # Without a SONAME on the imported .so, the linker records its
    # absolute build path in DT_NEEDED and loadLibrary fails on
    # device. The core is also built with -Wl,-soname (see
    # core/.cargo/config.toml); this is the second line of defense.
    IMPORTED_SONAME libguiltyears_core.so)

add_library(guiltyears_jni SHARED jni_bridge.cpp)
target_link_libraries(guiltyears_jni guiltyears_core)
