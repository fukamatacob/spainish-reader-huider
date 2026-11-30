#!/usr/bin/env python3
"""Compare repeat runs of every configuration, excluding timing/memory fields."""

from __future__ import annotations

import json
from pathlib import Path

import numpy as np

from compact_common import BASE_DIR, LOCAL, read_jsonl, sha256_bytes, canonical_json


CONFIGS = {
    "full": (LOCAL / "runs/full", LOCAL / "runs/full-run2"),
    "truncated": (LOCAL / "runs/truncated", LOCAL / "runs/truncated-run2"),
    "onnx_fp32": (LOCAL / "runs/onnx_fp32", LOCAL / "runs/onnx_fp32-run2"),
    "onnx_int8": (LOCAL / "runs/onnx_int8", LOCAL / "runs/onnx_int8-run2"),
}


def semantic(value):
    if isinstance(value, dict):
        return {key: semantic(item) for key, item in value.items() if key not in {"timing", "memory", "latency_ms", "run_label"}}
    if isinstance(value, list):
        return [semantic(item) for item in value]
    return value


def compare_jsonl(first: Path, second: Path) -> dict:
    a = read_jsonl(first)
    b = read_jsonl(second)
    semantic_equal = semantic(a) == semantic(b)
    return {
        "records": len(a),
        "semantic_equal": semantic_equal,
        "semantic_sha256_run1": sha256_bytes(canonical_json(semantic(a))),
        "semantic_sha256_run2": sha256_bytes(canonical_json(semantic(b))),
    }


def main() -> int:
    report = {
        "schema_version": "aligner-compact-repeat-v1",
        "task": "ALIGNER-COMPACT-01",
        "excluded_fields": ["timing", "memory", "latency_ms", "run_label"],
        "configurations": {},
        "differences": [],
    }
    for configuration, (first, second) in CONFIGS.items():
        entry = {"files": {}, "vectors": {}}
        for method in ("argmax", "itermax"):
            for policy in ("tap", "u_longest"):
                name = f"predictions-{method}-{policy}.jsonl"
                result = compare_jsonl(first / name, second / name)
                entry["files"][name] = result
                if not result["semantic_equal"]:
                    report["differences"].append(f"{configuration}/{name}")
        for name in ("raw-alignments.jsonl", "model-inputs.jsonl"):
            result = compare_jsonl(first / name, second / name)
            entry["files"][name] = result
            if not result["semantic_equal"]:
                report["differences"].append(f"{configuration}/{name}")
        for path in sorted((first / "vectors").glob("*.npz")):
            other = second / "vectors" / path.name
            a = np.load(path)
            b = np.load(other)
            equal = all(np.array_equal(a[side], b[side]) for side in ("source", "target"))
            entry["vectors"][path.stem] = {
                "exact_equal": bool(equal),
                "source_sha256": sha256_bytes(a["source"].tobytes()),
                "target_sha256": sha256_bytes(a["target"].tobytes()),
            }
            if not equal:
                report["differences"].append(f"{configuration}/vectors/{path.name}")
        entry["all_semantic_equal"] = (
            all(item["semantic_equal"] for item in entry["files"].values())
            and all(item["exact_equal"] for item in entry["vectors"].values())
        )
        entry["cases"] = len(entry["vectors"])
        report["configurations"][configuration] = entry
    report["status"] = "IDENTICAL" if not report["differences"] else "DIFFERENCES_PRESERVED"
    (BASE_DIR / "repeat-comparison.json").write_text(
        json.dumps(report, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({"status": report["status"], "differences": len(report["differences"]), "configurations": {key: value["all_semantic_equal"] for key, value in report["configurations"].items()}}, sort_keys=True))
    return 0 if not report["differences"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
