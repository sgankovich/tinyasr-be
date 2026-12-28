cmake_minimum_required(VERSION 3.22.1)
project(tinyasr_dictation_jni LANGUAGES CXX)

if(NOT ANDROID_ABI STREQUAL "arm64-v8a")
    message(FATAL_ERROR "TinyASR Dictation supports only arm64-v8a")
endif()

if(NOT DEFINED TINYASR_BRIDGE_DIR OR NOT DEFINED TINYASR_TARGET_DIR)
    message(FATAL_ERROR "TINYASR_BRIDGE_DIR and TINYASR_TARGET_DIR are required")
endif()

add_library(tinyasr_dictation_bridge STATIC IMPORTED)
set_target_properties(tinyasr_dictation_bridge PROPERTIES
    IMPORTED_LOCATION "${TINYASR_TARGET_DIR}/aarch64-linux-android/release/libtinyasr_dictation_bridge.a"
)

add_library(tinyasr_dictation_jni SHARED tinyasr_jni.cpp)
target_include_directories(tinyasr_dictation_jni PRIVATE "${TINYASR_BRIDGE_DIR}/include")
target_compile_options(tinyasr_dictation_jni PRIVATE -Wall -Wextra -Wpedantic)
target_link_libraries(tinyasr_dictation_jni
    tinyasr_dictation_bridge
    android
    log
    dl
    m
)
