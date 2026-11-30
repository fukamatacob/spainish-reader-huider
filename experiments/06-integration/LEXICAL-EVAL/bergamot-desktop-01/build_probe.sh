#!/usr/bin/env bash
# Reproducible native build of the upstream Bergamot translator + probe.
#
# This script clones the pinned upstream commit into the ignored local
# directory .bergamot-src/, applies the three recorded build-compatibility
# patches, and builds only `bergamot_probe`. It never downloads model weights.
set -euo pipefail

EXPERIMENT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$EXPERIMENT_DIR/../../../.." && pwd)"
SRC="$ROOT/.bergamot-src"
COMMIT="9271618ebbdc5d21ac4dc4df9e72beb7ce644774"
BUILD="$SRC/build-native"
JOBS="${JOBS:-$(sysctl -n hw.ncpu 2>/dev/null || echo 4)}"

if [ ! -d "$SRC/.git" ]; then
  git clone https://github.com/browsermt/bergamot-translator.git "$SRC"
  git -C "$SRC" checkout "$COMMIT"
  git -C "$SRC" submodule update --init --recursive --depth 1
fi

apply_patch() {
  local repo="$1"
  local patch="$2"
  if git -C "$repo" apply --reverse --check "$patch" >/dev/null 2>&1; then
    echo "already applied: $patch"
  elif git -C "$repo" apply --check "$patch" >/dev/null 2>&1; then
    git -C "$repo" apply "$patch"
    echo "applied: $patch"
  else
    echo "cannot apply patch cleanly: $patch" >&2
    exit 1
  fi
}

apply_patch "$SRC" "$EXPERIMENT_DIR/patches/0001-add-probe-target.patch"
apply_patch "$SRC/3rd_party/marian-dev" "$EXPERIMENT_DIR/patches/0002-marian-build-compat.patch"
apply_patch "$SRC/3rd_party/marian-dev/src/3rd_party/sentencepiece" "$EXPERIMENT_DIR/patches/0003-sentencepiece-build-compat.patch"

cmake -S "$SRC" -B "$BUILD" \
  -DCMAKE_BUILD_TYPE=Release \
  -DCOMPILE_TESTS=OFF \
  -DCOMPILE_PYTHON=OFF \
  -DUSE_STATIC_LIBS=ON \
  -DCMAKE_POLICY_VERSION_MINIMUM=3.5 \
  -DBERGAMOT_PROBE_SOURCE="$EXPERIMENT_DIR/bergamot_probe.cpp"

cmake --build "$BUILD" --target bergamot_probe -j "$JOBS"

echo "probe: $BUILD/app/bergamot_probe"
"$BUILD/app/bergamot" --version || true
