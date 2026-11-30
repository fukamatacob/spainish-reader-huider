#!/usr/bin/env bash
# Reproducible Android arm64 build of the pinned Bergamot translator + JNI bridge.
# Local-only asset provisioning is described in ../README.md.
set -euo pipefail

EXPERIMENT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ROOT="$(cd "$EXPERIMENT_DIR/../../../.." && pwd)"
SRC="$ROOT/.bergamot-src"
BUILD="$ROOT/build-android-native"
SDK="${ANDROID_HOME:-$ROOT/main/.cache/tools/android-sdk}"
NDK_VERSION="28.2.13676358"
CMAKE_VERSION="3.31.6"
COMMIT="9271618ebbdc5d21ac4dc4df9e72beb7ce644774"

if [ ! -d "$SRC/.git" ]; then
  git clone https://github.com/browsermt/bergamot-translator.git "$SRC"
  git -C "$SRC" checkout "$COMMIT"
  git -C "$SRC" submodule update --init --recursive --depth 1
fi

apply_patch() {
  local repo="$1"
  local patch="$2"
  if git -C "$repo" apply --reverse --check "$patch" >/dev/null 2>&1; then
    echo "already applied: $(basename "$patch")"
  elif git -C "$repo" apply --check "$patch" >/dev/null 2>&1; then
    git -C "$repo" apply "$patch"
    echo "applied: $(basename "$patch")"
  else
    echo "cannot apply patch cleanly: $patch" >&2
    exit 1
  fi
}

apply_patch "$SRC" "$EXPERIMENT_DIR/native/patches/0001-add-probe-target.patch"
apply_patch "$SRC/3rd_party/marian-dev" "$EXPERIMENT_DIR/native/patches/0002-marian-build-compat.patch"
apply_patch "$SRC/3rd_party/marian-dev/src/3rd_party/sentencepiece" "$EXPERIMENT_DIR/native/patches/0003-sentencepiece-build-compat.patch"
apply_patch "$SRC" "$EXPERIMENT_DIR/native/patches/0004-android-app-cmake.patch"
apply_patch "$SRC/3rd_party/marian-dev" "$EXPERIMENT_DIR/native/patches/0005-android-exception-callstack.patch"

"$SDK/cmake/$CMAKE_VERSION/bin/cmake" \
  -S "$EXPERIMENT_DIR/native" -B "$BUILD" -G Ninja \
  -DCMAKE_MAKE_PROGRAM="$SDK/cmake/$CMAKE_VERSION/bin/ninja" \
  -DCMAKE_TOOLCHAIN_FILE="$SDK/ndk/$NDK_VERSION/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-28 -DANDROID_STL=c++_shared \
  -DCMAKE_BUILD_TYPE=Release \
  -DBERGAMOT_SOURCE="$SRC" \
  -DBERGAMOT_PROBE_SOURCE="$ROOT/experiments/06-integration/LEXICAL-EVAL/bergamot-desktop-01/bergamot_probe.cpp"

"$SDK/cmake/$CMAKE_VERSION/bin/cmake" --build "$BUILD" --target bergamot_android bergamot_probe_android -j "${JOBS:-8}"

mkdir -p "$EXPERIMENT_DIR/app/src/main/jniLibs/arm64-v8a"
cp "$BUILD/libbergamot_android.so" "$EXPERIMENT_DIR/app/src/main/jniLibs/arm64-v8a/"
cp "$SDK/ndk/$NDK_VERSION/toolchains/llvm/prebuilt/darwin-x86_64/sysroot/usr/lib/aarch64-linux-android/libc++_shared.so" \
  "$EXPERIMENT_DIR/app/src/main/jniLibs/arm64-v8a/"
echo "native library: $BUILD/libbergamot_android.so"
