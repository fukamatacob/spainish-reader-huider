#!/usr/bin/env python3
"""Compare two complete B runs, excluding timing/memory metadata."""

from __future__ import annotations

import argparse
import json
from pathlib import Path
from typing import Any

from benchmark_common import canonical_json, read_jsonl, sha256_bytes

FILES = (
    "b1/mt-only.jsonl",
    "b1/predictions-native.jsonl",
    "b1/predictions-html.jsonl",
    "b1/model-inputs.jsonl",
    "b1/raw-probe.jsonl",
    "b2/predictions-argmax.jsonl",
    "b2/predictions-itermax.jsonl",
    "b2/raw-alignments.jsonl",
    "b2/model-inputs.jsonl",
)


TIMING_FIELDS = {
    "latency_ms",
    "memory",
    "timing",
    "translate_ms",
    "total_ms",
    "model_load_ms",
    "probe_wall_ms",
    "peak_rss_kb",
    "run_started_utc",
    "run_ended_utc",
    "warmup_translate_ms",
    "warmup_total_ms",
}


def semantic(value: Any) -> Any:
    if isinstance(value, dict):
        return {
            key: semantic(item)
            for key, item in value.items()
            if key not in TIMING_FIELDS
        }
    if isinstance(value, list):
        return [semantic(item) for item in value]
    return value


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--run1", type=Path, required=True)
    parser.add_argument("--run2", type=Path, required=True)
    parser.add_argument("--out", type=Path, default=None)
    args = parser.parse_args()
    report: dict[str, Any] = {
        "schema_version": "generalization-benchmark-repeat-comparison-v1",
        "benchmark": "GENERALIZATION-01-B",
        "files": {},
        "differences": [],
        "excluded_timing_fields": sorted(TIMING_FIELDS),
        "raw_bergamot_probe_included": True,
    }
    all_equal = True
    for relative in FILES:
        first = read_jsonl(args.run1 / relative)
        second = read_jsonl(args.run2 / relative)
        first_hash = sha256_bytes(canonical_json([semantic(item) for item in first]))
        second_hash = sha256_bytes(canonical_json([semantic(item) for item in second]))
        equal = first_hash == second_hash and len(first) == len(second)
        all_equal = all_equal and equal
        info = {
            "records_first": len(first),
            "records_second": len(second),
            "semantic_sha256_first": first_hash,
            "semantic_sha256_second": second_hash,
            "semantic_equal": equal,
        }
        if not equal:
            for index, (left, right) in enumerate(zip(first, second)):
                if semantic(left) != semantic(right):
                    report["differences"].append(
                        {
                            "file": relative,
                            "index": index,
                            "case_id": left.get("case_id"),
                            "first_sha256": sha256_bytes(canonical_json(semantic(left))),
                            "second_sha256": sha256_bytes(canonical_json(semantic(right))),
                        }
                    )
        report["files"][relative] = info
    report["status"] = "IDENTICAL" if all_equal else "DIFFERENCES_PRESERVED"
    out = args.out or (args.run1.parent / "repeat-comparison.json")
    out.write_text(
        json.dumps(report, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({"status": report["status"], "differences": len(report["differences"])}))
    return 0 if all_equal else 1


if __name__ == "__main__":
    raise SystemExit(main())
