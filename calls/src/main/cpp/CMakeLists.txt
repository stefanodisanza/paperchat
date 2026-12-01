# PaperChat call engine: Telegram's tgcalls + WebRTC, built with the CMake files of Telegram X
# (github.com/TGX-Android/Telegram-X, GPLv3), whose sources are fetched into .toolchain/tgx-src.
# Audio calls only, as in Telegram X. libvpx and FFmpeg come prebuilt from tools/build-calls-deps.sh.
cmake_minimum_required(VERSION 3.22.1 FATAL_ERROR)
project(paperchat_calls VERSION 1.0.0 LANGUAGES C CXX ASM)

if(NOT EXISTS "${TGX_ROOT_DIR}/app/jni/tgvoip/CMakeLists.txt")
  message(FATAL_ERROR "Telegram X sources not found in ${TGX_ROOT_DIR}: run tools/fetch-calls.sh")
endif()

set(THIRDPARTY_DIR "${TGX_ROOT_DIR}/app/jni/third_party")
# WebRTC includes "third_party/libyuv/...", resolved from the top source dir as in Telegram X's tree.
file(CREATE_LINK "${THIRDPARTY_DIR}" "${CMAKE_CURRENT_SOURCE_DIR}/third_party" SYMBOLIC)
set(UTILS_DIR "${THIRDPARTY_DIR}/jni-utils")
set(OPUS_DIR "${THIRDPARTY_DIR}/opus")
set(DEPS_DIR "${CALLS_DEPS_DIR}/${ANDROID_ABI}")
set(CMAKE_SKIP_RPATH ON)

add_compile_options(
  "$<$<CONFIG:Release,RelWithDebInfo,MinSizeRel>:-ffunction-sections>"
  "$<$<CONFIG:Release,RelWithDebInfo,MinSizeRel>:-fdata-sections>"
  "$<$<CONFIG:Release,RelWithDebInfo,MinSizeRel>:-fvisibility=hidden>"
  "$<$<CONFIG:Release,RelWithDebInfo,MinSizeRel>:-fvisibility-inlines-hidden>"
)
# bridge.h (Telegram X's JNI macros, GPLv3) is copied next to this file: tgvoip's CMake looks in CMAKE_HOME_DIRECTORY.

# OpenSSL: the same static build used for TDLib (tools/build-tdlib.sh).
add_library(crypto STATIC IMPORTED)
set_target_properties(crypto PROPERTIES IMPORTED_LOCATION "${OPENSSL_DIR}/${ANDROID_ABI}/lib/libcrypto.a")
target_include_directories(crypto INTERFACE "${OPENSSL_DIR}/${ANDROID_ABI}/include")
add_library(ssl STATIC IMPORTED)
set_target_properties(ssl PROPERTIES IMPORTED_LOCATION "${OPENSSL_DIR}/${ANDROID_ABI}/lib/libssl.a")
target_include_directories(ssl INTERFACE "${OPENSSL_DIR}/${ANDROID_ABI}/include")
target_link_libraries(ssl INTERFACE crypto)

# opus
add_subdirectory("${OPUS_DIR}" "${CMAKE_BINARY_DIR}/third_party/opus" EXCLUDE_FROM_ALL)
# jni-utils
add_subdirectory("${UTILS_DIR}" "${CMAKE_BINARY_DIR}/third_party/jni-utils")
# yuv
set(YUV_DIR "${THIRDPARTY_DIR}/libyuv")
add_subdirectory("${YUV_DIR}" "${CMAKE_BINARY_DIR}/third_party/libyuv" EXCLUDE_FROM_ALL)
if(TARGET yuv_shared)
  set_target_properties(yuv_shared PROPERTIES EXCLUDE_FROM_ALL TRUE EXCLUDE_FROM_DEFAULT_BUILD TRUE)
endif()
target_include_directories(yuv PUBLIC "${YUV_DIR}/include")
# cpufeatures (NDK)
add_library(cpufeatures STATIC "${ANDROID_NDK}/sources/android/cpufeatures/cpu-features.c")
target_include_directories(cpufeatures PUBLIC "${ANDROID_NDK}/sources/android/cpufeatures")
target_link_libraries(cpufeatures dl)
# vpx, avcodec (prebuilt)
add_library(vpx STATIC IMPORTED)
set_target_properties(vpx PROPERTIES IMPORTED_LOCATION "${DEPS_DIR}/lib/libvpx.a")
target_include_directories(vpx INTERFACE "${DEPS_DIR}/include")
foreach(LIB avcodec avutil)
  add_library(${LIB} STATIC IMPORTED)
  set_target_properties(${LIB} PROPERTIES IMPORTED_LOCATION "${DEPS_DIR}/lib/lib${LIB}.a")
  target_include_directories(${LIB} INTERFACE "${DEPS_DIR}/include")
endforeach()
target_link_libraries(avcodec INTERFACE avutil)

# Telegram X's call engine and its JNI layer (tgcallsjni).
add_subdirectory("${TGX_ROOT_DIR}/app/jni/tgvoip" "${CMAKE_BINARY_DIR}/tgvoip")
# onFatalError, normally in Telegram X's bridge.cpp (which pulls its logging).
target_sources(tgcallsjni PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}/bridge_stub.cpp")
