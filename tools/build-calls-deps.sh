#!/usr/bin/env bash
# Builds the two call-engine dependencies that need their own configure scripts (libvpx, FFmpeg with only the
# H.264 decoder WebRTC uses), for arm64-v8a with NDK 30, from the sources pinned by Telegram X.
# Output: .toolchain/calls-deps/arm64-v8a/{lib,include}. The rest of the engine is built by Gradle (calls/).
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/../.." && pwd)
source "$ROOT/env.sh"
NDK="$ANDROID_HOME/ndk/30.0.16248370"
TGX="$ROOT/.toolchain/tgx-src"
OUT="$ROOT/.toolchain/calls-deps/arm64-v8a"
API=29
TC="$NDK/toolchains/llvm/prebuilt/darwin-x86_64"
SYSROOT="$TC/sysroot"
export PATH="$TC/bin:$PATH"
export CC="$TC/bin/clang --target=aarch64-linux-android$API" CXX="$TC/bin/clang++ --target=aarch64-linux-android$API"
export AR="$TC/bin/llvm-ar" NM="$TC/bin/llvm-nm" RANLIB="$TC/bin/llvm-ranlib" STRIP="$TC/bin/llvm-strip" LD="$CC" AS="$CC"
CFLAGS_COMMON="-O2 -fPIC -ffunction-sections -fdata-sections -fvisibility=hidden -march=armv8-a -w"
mkdir -p "$OUT" "$ROOT/.toolchain/calls-deps/build"
# WebRTC includes "third_party/opus/src/...": point it at the Opus Telegram X pins.
mkdir -p "$TGX/app/jni/tgvoip/third_party/webrtc_deps/third_party/opus"
ln -sfn ../../../../../third_party/opus "$TGX/app/jni/tgvoip/third_party/webrtc_deps/third_party/opus/src"

if [ ! -f "$OUT/lib/libvpx.a" ]; then
  echo "== libvpx"
  B="$ROOT/.toolchain/calls-deps/build/libvpx"; rm -rf "$B"; mkdir -p "$B"; cd "$B"
  CFLAGS="$CFLAGS_COMMON" CXXFLAGS="$CFLAGS_COMMON" "$TGX/app/jni/third_party/libvpx/configure" \
    --libc="$SYSROOT" --prefix="$OUT" --target=arm64-android-gcc --as=auto \
    --disable-docs --enable-pic --enable-static --enable-small --enable-optimizations \
    --enable-better-hw-compatibility --enable-realtime-only --enable-vp8 --enable-vp9 --disable-webm-io \
    --disable-examples --disable-tools --disable-debug --disable-unit-tests --disable-libyuv --size-limit=8192x8192 \
    --enable-runtime-cpu-detect > configure.log
  make -j8 > make.log && make install > /dev/null
fi

if [ ! -f "$OUT/lib/libavcodec.a" ]; then
  echo "== ffmpeg (h264 decoder only)"
  B="$ROOT/.toolchain/calls-deps/build/ffmpeg"; rm -rf "$B"; mkdir -p "$B"; cd "$B"
  "$TGX/app/jni/third_party/ffmpeg/configure" \
    --prefix="$OUT" --sysroot="$SYSROOT" --cc="$CC" --cxx="$CXX" --ar="$AR" --nm="$NM" --ranlib="$RANLIB" --strip="$STRIP" \
    --arch=aarch64 --target-os=linux --enable-cross-compile --enable-pic --disable-shared --enable-static --enable-small \
    --extra-cflags="$CFLAGS_COMMON" --disable-everything --disable-doc --disable-programs --disable-network \
    --disable-zlib --disable-avdevice --disable-avformat --disable-swresample --disable-swscale --disable-avfilter \
    --disable-debug --disable-x86asm --enable-neon --enable-pthreads --enable-decoder=h264 --enable-parser=h264 \
    --disable-linux-perf --disable-vulkan > configure.log
  make -j8 > make.log && make install > /dev/null
fi
ls -la "$OUT/lib"
echo "calls deps ready in $OUT"
