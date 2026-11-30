#!/usr/bin/env python3
"""Compare two identical-config SimAlign runs, excluding timing and memory."""

from __future__ import annotations

import argparse
import json
from pathlib import Path
from typing import Any

from simalign_core import canonical_json, sha256_bytes

BASE_DIR = Path(__file__).resolve().parent
FILES = (
    "predictions-argmax.jsonl",
    "predictions-itermax.jsonl",
    "raw-alignments.jsonl",
    "model-inputs.jsonl",
)


def semantic(value: Any) -> Any:
    """Strip timing/memory fields; keep every semantic output and evidence field."""
    if isinstance(value, dict):
        return {
            key: semantic(item)
            for key, item in value.items()
            if key not in {"latency_ms", "memory", "timing", "started_at_utc", "finished_at_utc"}
        }
    if isinstance(value, list):
        return [semantic(item) for item in value]
    return value


def read_jsonl(path: Path) -> list[dict[str, Any]]:
    return [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines()]


def hash_records(records: list[dict[str, Any]]) -> str:
    return sha256_bytes(canonical_json([semantic(record) for record in records]))


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--first", type=Path, default=BASE_DIR)
    parser.add_argument("--second", type=Path, default=BASE_DIR / "repeat")
    parser.add_argument("--out", type=Path, default=BASE_DIR / "repeat-comparison.json")
    args = parser.parse_args()

    report: dict[str, Any] = {
        "schema_version": "simalign-repeat-comparison-v1",
        "experiment_id": "SIMALIGN-DESKTOP-01",
        "excluded_from_semantic_comparison": [
            "latency_ms",
            "memory",
            "alignment.timing",
            "run timestamps",
        ],
        "files": {},
        "differences": [],
    }
    all_equal = True
    for filename in FILES:
        first = read_jsonl(args.first / filename)
        second = read_jsonl(args.second / filename)
        first_hash = hash_records(first)
        second_hash = hash_records(second)
        equal = first_hash == second_hash
        all_equal = all_equal and equal
        file_report = {
            "records_first": len(first),
            "records_second": len(second),
            "semantic_sha256_first": first_hash,
            "semantic_sha256_second": second_hash,
            "semantic_equal": equal,
        }
        if len(first) != len(second):
            file_report["case_id_sets_equal"] = False
            all_equal = False
        else:
            ids_first = [record.get("case_id") for record in first]
            ids_second = [record.get("case_id") for record in second]
            file_report["case_id_sets_equal"] = ids_first == ids_second
            if ids_first != ids_second:
                all_equal = False
            if not equal:
                for index, (left, right) in enumerate(zip(first, second)):
                    if semantic(left) != semantic(right):
                        report["differences"].append(
                            {
                                "file": filename,
                                "index": index,
                                "case_id": left.get("case_id"),
                                "first": semantic(left),
                                "second": semantic(right),
                            }
                        )
        report["files"][filename] = file_report

    report["semantic_equal"] = all_equal
    report["status"] = "IDENTICAL" if all_equal else "DIFFERENCES_PRESERVED"
    args.out.write_text(
        json.dumps(report, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    print(
        json.dumps(
            {
                "status": report["status"],
                "semantic_equal": all_equal,
                "differences": len(report["differences"]),
                "out": str(args.out),
            },
            sort_keys=True,
        )
    )
    return 0 if all_equal else 1


if __name__ == "__main__":
    raise SystemExit(main())
