#!/usr/bin/env python3
"""Download the pinned dict-xs snapshot into the ignored local model cache."""
from __future__ import annotations

import pathlib
from huggingface_hub import snapshot_download

REVISION = "6313038489e2352c27323383ad3211a58cf174b0"
PATTERNS = [
    "config.json",
    "generation_config.json",
    "model.safetensors",
    "tokenizer.json",
    "tokenizer_config.json",
    "special_tokens_map.json",
    "added_tokens.json",
    "merges.txt",
    "vocab.json",
    "chat_template.jinja",
    "README.md",
]
TARGET = pathlib.Path(__file__).resolve().parents[4] / ".model-cache"

if __name__ == "__main__":
    TARGET.mkdir(parents=True, exist_ok=True)
    path = snapshot_download(
        repo_id="ikhou/dict-xs",
        revision=REVISION,
        allow_patterns=PATTERNS,
        local_dir=str(TARGET),
    )
    print(path)
