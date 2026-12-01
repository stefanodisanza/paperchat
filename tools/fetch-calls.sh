#!/usr/bin/env bash
# Fetches the sources of PaperChat's call engine: Telegram X (GPLv3) and the submodules its tgcalls build needs,
# at the commits Telegram X pins. Shallow clones; the huge Chromium repositories only in part (sparse).
# Then: tools/build-calls-deps.sh, and Gradle builds the rest (module :calls).
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/../.." && pwd)
TGX="$ROOT/.toolchain/tgx-src"
[ -d "$TGX/.git" ] || git clone --depth 1 --no-recurse-submodules https://github.com/TGX-Android/Telegram-X.git "$TGX"
cd "$TGX"
for p in tgvoip/third_party/{tgcalls,webrtc,abseil-cpp,crc32c,libevent,libsrtp,openh264,rnnoise,usrsctp} \
         third_party/{jni-utils,opus,libyuv,libvpx,ffmpeg}; do
  echo "== $p"; git submodule update --init --depth 1 "app/jni/$p"
done
sparse() { # path, dirs...
  local path=$1; shift
  local url commit
  url=$(git config -f .gitmodules --get-regexp 'submodule\..*\.path' | awk -v p="$path" '$2==p{print $1}' | sed 's/\.path$/.url/' | xargs -I{} git config -f .gitmodules {})
  commit=$(git ls-tree HEAD "$path" | awk '{print $3}')
  echo "== $path (sparse: $*)"
  rm -rf "$path"; mkdir -p "$path"
  (cd "$path" && git init -q && git remote add origin "$url" && git sparse-checkout init --cone && git sparse-checkout set "$@" \
    && git fetch -q --depth 1 --filter=blob:none origin "$commit" && git checkout -q FETCH_HEAD)
}
sparse app/jni/tgvoip/third_party/webrtc_deps/third_party pffft rnnoise abseil-cpp libyuv jni_zero
sparse app/jni/tgvoip/third_party/webrtc_deps/base allocator numerics
echo "Telegram X call sources ready in $TGX"
