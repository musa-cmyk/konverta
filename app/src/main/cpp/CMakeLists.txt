cmake_minimum_required(VERSION 3.22.1)
project(konverta C)

# LAME 3.99.5 (LGPL), built from source so MP3 export needs no other app or download.
file(GLOB LAME_SOURCES ${CMAKE_CURRENT_SOURCE_DIR}/lame/libmp3lame/*.c)

add_library(mp3lame SHARED
        ${LAME_SOURCES}
        mp3enc.c
        mp3_jni.c)

target_include_directories(mp3lame PRIVATE
        ${CMAKE_CURRENT_SOURCE_DIR}
        ${CMAKE_CURRENT_SOURCE_DIR}/lame/include
        ${CMAKE_CURRENT_SOURCE_DIR}/lame/libmp3lame)

target_compile_definitions(mp3lame PRIVATE
        STDC_HEADERS
        HAVE_STDINT_H
        HAVE_LIMITS_H
        ieee754_float32_t=float)

target_compile_options(mp3lame PRIVATE -O2 -w)
target_link_libraries(mp3lame m)
# 16 KB page size support (required for new apps on Google Play, Android 15+)
target_link_options(mp3lame PRIVATE "-Wl,-z,max-page-size=16384")
