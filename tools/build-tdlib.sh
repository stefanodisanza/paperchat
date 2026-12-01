#!/usr/bin/env bash
# Compila TDLib dal codice ufficiale (github.com/tdlib/td) per arm64-v8a, interfaccia Java,
# e la copia in paperchat/tdlib/ (java/ con Client.java e TdApi.java, libs/ con libtdjni.so).
# Prima volta: ~1 ora. Servono NDK 23.2.8568313 e CMake 3.22.1 nell'SDK di .toolchain, PHP e gperf.
#   TDLIB_COMMIT=<hash> tools/build-tdlib.sh   per una versione precisa (default: quella in tdlib.version)
set -euo pipefail
HERE=$(cd "$(dirname "$0")/.." && pwd)
ROOT=$(cd "$HERE/.." && pwd)
source "$ROOT/env.sh"
TD="$ROOT/.toolchain/td-src"
NDK=23.2.8568313
COMMIT=${TDLIB_COMMIT:-$(cat "$HERE/tools/tdlib.version" 2>/dev/null || true)}

[ -d "$TD" ] || git clone https://github.com/tdlib/td.git "$TD"
if [ -n "$COMMIT" ] && [ "$(git -C "$TD" rev-parse HEAD)" != "$COMMIT" ]; then
  git -C "$TD" fetch --depth 1 origin "$COMMIT"
  git -C "$TD" checkout -q "$COMMIT"
fi

cd "$TD/example/android"
if [ ! -d third-party/openssl/arm64-v8a ]; then
  rm -rf third-party/openssl
  # Lo script ufficiale compila OpenSSL per 4 architetture: al Kompakt serve solo arm64.
  sed 's/for ABI in arm64-v8a armeabi-v7a x86_64 x86 ;/for ABI in arm64-v8a ;/' build-openssl.sh > build-openssl-arm64.sh
  bash build-openssl-arm64.sh "$ANDROID_HOME" "$NDK" third-party/openssl
fi
# Generatori eseguiti sul Mac: con alcune Command Line Tools il compilatore non trova
# gli header C++ (<atomic>). Si preconfigura la cartella host con -isystem: CMake lo
# ricorda nella cache e lo script ufficiale la riusa, senza toccare le build Android.
LIBCXX="$(xcrun --show-sdk-path)/usr/include/c++/v1"
if [ ! -f build-native-Java/CMakeCache.txt ] && [ -d "$LIBCXX" ]; then
  rm -rf build-native-Java && mkdir build-native-Java
  (cd build-native-Java && PATH="$ANDROID_HOME/cmake/3.22.1/bin:$PATH" \
    cmake -DCMAKE_CXX_FLAGS="-isystem $LIBCXX" -DTD_GENERATE_SOURCE_FILES=ON ..)
fi
bash build-tdlib.sh "$ANDROID_HOME" "$NDK" third-party/openssl c++_static Java 29 arm64-v8a

rm -rf "$HERE/tdlib"
mkdir -p "$HERE/tdlib"
cp -R tdlib/java tdlib/libs "$HERE/tdlib/"
STRIP="$ANDROID_HOME/ndk/$NDK/toolchains/llvm/prebuilt/darwin-x86_64/bin/llvm-strip"
for so in "$HERE"/tdlib/libs/*/*.so; do "$STRIP" --strip-unneeded "$so"; done
git -C "$TD" rev-parse HEAD > "$HERE/tdlib/COMMIT"
ls -la "$HERE"/tdlib/libs/*/
echo "TDLib $(cat "$HERE/tdlib/COMMIT") pronta in $HERE/tdlib"
