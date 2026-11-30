#!/usr/bin/env python3
"""Record actual Git and file identity of the frozen SimAlign/mBERT reference."""

from __future__ import annotations

import json
import subprocess

from compact_common import (
    BASE_DIR,
    MODEL_DIR,
    MODEL_REVISION,
    MODEL_SHA256,
    MODEL_WEIGHTS_BYTES,
    SIMALIGN_EXP,
    SIMALIGN_REFERENCE_COMMIT,
    SIMALIGN_SRC,
    SIMALIGN_WT,
    SIMALIGN_COMMIT,
    SIMALIGN_TREE,
    file_manifest,
)


def display_path(value):
    text = str(value)
    root = str(BASE_DIR.parents[4].parent)
    if text.startswith(root + "/"):
        return text[len(root) + 1 :]
    return text


def sanitize(value):
    if isinstance(value, str):
        return display_path(value)
    if isinstance(value, list):
        return [sanitize(item) for item in value]
    if isinstance(value, dict):
        return {key: sanitize(item) for key, item in value.items()}
    return value


def git(path, *args):
    result = subprocess.run(["git", "-C", str(path), *args], capture_output=True, text=True, check=True)
    return result.stdout.strip()


def source_dirty(path) -> bool:
    for line in git(path, "status", "--porcelain=v1").splitlines():
        candidate = line[3:].strip()
        if candidate.endswith(".pyc") or "__pycache__/" in candidate:
            continue
        return True
    return False


def main() -> int:
    model_files = {
        name: file_manifest(MODEL_DIR / name)
        for name in (
            "model.safetensors",
            "config.json",
            "tokenizer.json",
            "tokenizer_config.json",
            "vocab.txt",
        )
    }
    report = {
        "schema_version": "aligner-compact-reference-identity-v1",
        "task": "ALIGNER-COMPACT-01",
        "simalign_worktree": {
            "path": str(SIMALIGN_WT),
            "head": git(SIMALIGN_WT, "rev-parse", "HEAD"),
            "tree": git(SIMALIGN_WT, "rev-parse", "HEAD^{tree}"),
            "branch": git(SIMALIGN_WT, "branch", "--show-current"),
            "dirty": bool(git(SIMALIGN_WT, "status", "--porcelain=v1")),
            "source_dirty": source_dirty(SIMALIGN_WT),
            "expected_head": SIMALIGN_REFERENCE_COMMIT,
        },
        "simalign_upstream": {
            "path": str(SIMALIGN_SRC),
            "head": git(SIMALIGN_SRC, "rev-parse", "HEAD"),
            "tree": git(SIMALIGN_SRC, "rev-parse", "HEAD^{tree}"),
            "dirty": bool(git(SIMALIGN_SRC, "status", "--porcelain=v1")),
            "source_dirty": source_dirty(SIMALIGN_SRC),
            "expected_head": SIMALIGN_COMMIT,
            "expected_tree": SIMALIGN_TREE,
        },
        "mbert": {
            "repo_id": "google-bert/bert-base-multilingual-cased",
            "revision": MODEL_REVISION,
            "weights_sha256": MODEL_SHA256,
            "weights_bytes": MODEL_WEIGHTS_BYTES,
            "files": model_files,
        },
        "adapter": file_manifest(SIMALIGN_EXP / "simalign_adapter.py"),
        "core": file_manifest(SIMALIGN_EXP / "simalign_core.py"),
        "protocol": file_manifest(SIMALIGN_EXP / "protocol.json"),
        "model_evidence": file_manifest(SIMALIGN_EXP / "model-evidence.json"),
        "requirements_lock": file_manifest(SIMALIGN_EXP / "requirements.lock"),
    }
    report["status"] = "PASS" if (
        report["simalign_worktree"]["head"] == SIMALIGN_REFERENCE_COMMIT
        and not report["simalign_worktree"]["source_dirty"]
        and report["simalign_upstream"]["head"] == SIMALIGN_COMMIT
        and report["simalign_upstream"]["tree"] == SIMALIGN_TREE
        and not report["simalign_upstream"]["source_dirty"]
        and model_files["model.safetensors"]["sha256"] == MODEL_SHA256
        and model_files["model.safetensors"]["bytes"] == MODEL_WEIGHTS_BYTES
    ) else "FAIL"
    (BASE_DIR / "manifests/reference-identity.json").write_text(
        json.dumps(sanitize(report), ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({"status": report["status"], "simalign_head": report["simalign_worktree"]["head"], "upstream": report["simalign_upstream"]["head"]}, sort_keys=True))
    return 0 if report["status"] == "PASS" else 2


if __name__ == "__main__":
    raise SystemExit(main())
