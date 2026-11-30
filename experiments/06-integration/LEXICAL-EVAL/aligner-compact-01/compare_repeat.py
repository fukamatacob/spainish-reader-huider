#!/usr/bin/env python3
"""Compare repeat runs, including exact vector filename sets and both sides."""

from __future__ import annotations

import argparse
import json
from pathlib import Path

import numpy as np

from compact_common import BASE_DIR, LOCAL, read_jsonl, sha256_bytes, canonical_json

CONFIG_NAMES = ("full", "truncated", "onnx_fp32", "onnx_int8")


def semantic(value):
    if isinstance(value, dict):
        return {
            key: semantic(item)
            for key, item in value.items()
            if key not in {"timing", "memory", "latency_ms", "run_label"}
        }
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
    parser = argparse.ArgumentParser()
    parser.add_argument("--root", type=Path, default=LOCAL / "runs")
    parser.add_argument("--out", type=Path, default=BASE_DIR / "repeat-comparison.json")
    parser.add_argument("--expected-cases", type=int, default=100)
    args = parser.parse_args()
    root = args.root
    report = {
        "schema_version": "aligner-compact-repeat-v1",
        "task": "ALIGNER-COMPACT-01-EVIDENCE-R1",
        "root": str(root),
        "expected_cases": args.expected_cases,
        "excluded_fields": ["timing", "memory", "latency_ms", "run_label"],
        "configuration_order": list(CONFIG_NAMES),
        "configurations": {},
        "differences": [],
    }
    for configuration in CONFIG_NAMES:
        first = root / configuration
        second = root / f"{configuration}-run2"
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

        first_names = {path.name for path in (first / "vectors").glob("*.npz")}
        second_names = {path.name for path in (second / "vectors").glob("*.npz")}
        entry["vector_file_set_equal"] = first_names == second_names
        entry["vector_file_count_run1"] = len(first_names)
        entry["vector_file_count_run2"] = len(second_names)
        if first_names != second_names:
            report["differences"].append(f"{configuration}/vector-file-set")
        if len(first_names) != args.expected_cases or len(second_names) != args.expected_cases:
            report["differences"].append(f"{configuration}/vector-count")

        for name in sorted(first_names | second_names):
            a_path = first / "vectors" / name
            b_path = second / "vectors" / name
            if not a_path.exists() or not b_path.exists():
                report["differences"].append(f"{configuration}/vectors-missing/{name}")
                continue
            a = np.load(a_path)
            b = np.load(b_path)
            missing = [side for side in ("source", "target") if side not in a or side not in b]
            if missing:
                report["differences"].append(f"{configuration}/vectors-missing-array/{name}")
                entry["vectors"][name] = {"exact_equal": False, "missing_arrays": missing}
                continue
            if a["source"].size == 0 or a["target"].size == 0 or b["source"].size == 0 or b["target"].size == 0:
                report["differences"].append(f"{configuration}/vectors-empty/{name}")
                entry["vectors"][name] = {"exact_equal": False, "empty_array": True}
                continue
            equal = all(np.array_equal(a[side], b[side]) for side in ("source", "target"))
            entry["vectors"][name] = {
                "exact_equal": bool(equal),
                "source_shape": list(a["source"].shape),
                "target_shape": list(a["target"].shape),
                "source_sha256": sha256_bytes(a["source"].tobytes()),
                "target_sha256": sha256_bytes(a["target"].tobytes()),
            }
            if not equal:
                report["differences"].append(f"{configuration}/vectors/{name}")
        entry["cases"] = len(first_names | second_names)
        entry["all_semantic_equal"] = (
            all(item["semantic_equal"] for item in entry["files"].values())
            and entry["vector_file_set_equal"]
            and len(first_names) == args.expected_cases
            and all(item.get("exact_equal") for item in entry["vectors"].values())
        )
        report["configurations"][configuration] = entry
    report["status"] = "IDENTICAL" if not report["differences"] else "DIFFERENCES_PRESERVED"
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(
        json.dumps(report, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    print(
        json.dumps(
            {
                "status": report["status"],
                "differences": len(report["differences"]),
                "configurations": {
                    key: value["all_semantic_equal"]
                    for key, value in report["configurations"].items()
                },
            },
            sort_keys=True,
        )
    )
    return 0 if not report["differences"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
