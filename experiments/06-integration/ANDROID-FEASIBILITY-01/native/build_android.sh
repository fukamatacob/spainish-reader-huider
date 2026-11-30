#!/usr/bin/env bash
# Reproducible Android arm64 build of the pinned Bergamot translator + JNI bridge.
# Local-only asset provisioning is described in ../README.md.
set -euo pipefail

EXPERIMENT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ROOT="$(cd "$EXPERIMENT_DIR/../../.." && pwd)"
PROJECT_ROOT="$(cd "$ROOT/../.." && pwd)"
SRC="$ROOT/.bergamot-src"
BUILD="$ROOT/build-android-native"
SDK="${ANDROID_HOME:-$PROJECT_ROOT/main/.cache/tools/android-sdk}"
NDK_VERSION="28.2.13676358"
CMAKE_VERSION="3.31.6"
COMMIT="9271618ebbdc5d21ac4dc4df9e72beb7ce644774"

if [ ! -d "$SRC/.git" ]; then
  git clone https://github.com/browsermt/bergamot-translator.git "$SRC"
  git -C "$SRC" checkout "$COMMIT"
  git -C "$SRC" submodule update --init --recursive --depth 1
fi

verify_gitlink() {
  local repo="$1"
  local path="$2"
  local expected="$3"
  local actual
  actual="$(git -C "$repo" rev-parse "HEAD:$path" 2>/dev/null || true)"
  if [ "$actual" != "$expected" ]; then
    echo "pinned revision mismatch: $repo $path expected=$expected actual=${actual:-missing}" >&2
    exit 1
  fi
}

if [ "$(git -C "$SRC" rev-parse HEAD)" != "$COMMIT" ]; then
  echo "bergamot checkout HEAD is not the pinned commit $COMMIT" >&2
  exit 1
fi
verify_gitlink "$SRC" 3rd_party/marian-dev 2781d735d4a10dca876d61be587afdab2726293c
verify_gitlink "$SRC" 3rd_party/pybind11 9ec1128c7aac3d069a4ec2bd1dfc7f57c6526d1c
verify_gitlink "$SRC" 3rd_party/ssplit-cpp a311f9865ade34db1e8e080e6cc146f55dafb067
verify_gitlink "$SRC" bergamot-translator-tests a04432d7921bfa1dd62bc2e5cdca46b226f256de
verify_gitlink "$SRC/3rd_party/marian-dev" src/3rd_party/ruy 2d950b3bfa7ebfbe7a97ecb44b1cc4da5ac1d6f0
verify_gitlink "$SRC/3rd_party/marian-dev" src/3rd_party/sentencepiece ae41b7740d7006596bb9257e83340b2620db9d00
verify_gitlink "$SRC/3rd_party/marian-dev" src/3rd_party/simd_utils d0793d86aea9036a5bc77b9ca7791dff024168ca
verify_gitlink "$SRC/3rd_party/marian-dev" src/3rd_party/intgemm f7401513da71758dacce52fed1c7855549abee59
verify_gitlink "$SRC/3rd_party/marian-dev" src/3rd_party/fbgemm 0e33146d3e7f070c7de9494efef49147a9d20558
verify_gitlink "$SRC/3rd_party/marian-dev" src/3rd_party/onnxjs 924924b08e9596b41aeebada4a172f026be95f5a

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

if [ ! -x "$SDK/cmake/$CMAKE_VERSION/bin/cmake" ]; then
  echo "missing Android SDK CMake $CMAKE_VERSION under $SDK" >&2
  exit 1
fi
if [ ! -f "$SDK/ndk/$NDK_VERSION/build/cmake/android.toolchain.cmake" ]; then
  echo "missing Android NDK $NDK_VERSION under $SDK" >&2
  exit 1
fi
if [ "${VERIFY_ONLY:-0}" = "1" ]; then
  echo "source/toolchain verification OK: $COMMIT"
  exit 0
fi

if grep -q 'bergamot_probe' "$SRC/app/CMakeLists.txt" && grep -q 'if(NOT ANDROID)' "$SRC/app/CMakeLists.txt"; then
  echo "already applied: 0001-add-probe-target.patch (merged with 0004)"
else
  apply_patch "$SRC" "$EXPERIMENT_DIR/native/patches/0001-add-probe-target.patch"
fi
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
