#!/usr/bin/env python3
"""Fetch the pinned mBERT snapshot into the ignored local model cache."""

from __future__ import annotations

from pathlib import Path

from huggingface_hub import snapshot_download

REPO_ID = "google-bert/bert-base-multilingual-cased"
REVISION = "3f076fdb1ab68d5b2880cb87a0886f315b8146f8"
LOCAL_DIR = Path(__file__).resolve().parent / ".model-cache" / "bert-base-multilingual-cased"
ALLOW_PATTERNS = [
    "config.json",
    "vocab.txt",
    "tokenizer.json",
    "tokenizer_config.json",
    "model.safetensors",
    "README.md",
    ".gitattributes",
]


def main() -> int:
    path = snapshot_download(
        repo_id=REPO_ID,
        revision=REVISION,
        local_dir=str(LOCAL_DIR),
        allow_patterns=ALLOW_PATTERNS,
    )
    print(path)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
