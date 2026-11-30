#!/usr/bin/env bash
# Fetch the pinned Mozilla es-en base-memory Release model into the ignored
# local cache .bergamot-model/. Weights are never committed.
set -euo pipefail

EXPERIMENT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$EXPERIMENT_DIR/../../../.." && pwd)"
DEST="$ROOT/.bergamot-model"
BASE="https://storage.googleapis.com/moz-fx-translations-data--303e-prod-translations-data"
PREFIX="models/es-en/retrain_hr_HbNjJ60BTwmVTbhfFxuduA/exported"

mkdir -p "$DEST"
for name in model.esen.intgemm.alphas.bin lex.50.50.esen.s2t.bin vocab.esen.spm; do
  if [ ! -f "$DEST/$name" ]; then
    curl -fsSL "$BASE/$PREFIX/$name.gz" -o "$DEST/$name.gz"
    gzip -dkf "$DEST/$name.gz"
  fi
done

check() {
  local file="$1"
  local expected="$2"
  local actual
  actual="$(shasum -a 256 "$file" | awk '{print $1}')"
  if [ "$actual" != "$expected" ]; then
    echo "hash mismatch: $file" >&2
    echo "expected $expected" >&2
    echo "actual   $actual" >&2
    exit 1
  fi
  printf '%s  %s\n' "$actual" "$(basename "$file")"
}

check "$DEST/model.esen.intgemm.alphas.bin" "4aed7734152ae0045d1a69ae49c86cfda18f53c61f90e95e1d1de1c7c7c3b033"
check "$DEST/lex.50.50.esen.s2t.bin" "e2610211d3b9577d012638fe7e7e74ed7b4b708ce96b9e792e67c282a6492daa"
check "$DEST/vocab.esen.spm" "5ae254fa9b15aa182e70fd2a6186b1333c63a29a48043a9224c6aa4fcac058ad"

echo "model cache: $DEST"
