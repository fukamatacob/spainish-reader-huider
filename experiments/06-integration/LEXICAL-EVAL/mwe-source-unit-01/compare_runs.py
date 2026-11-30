#!/usr/bin/env python3
"""Compare two complete MWE-SOURCE-UNIT-01 runs."""

from __future__ import annotations

import argparse
import json
from pathlib import Path
from typing import Any

from mwe_core import canonical_json, sha256_bytes

FILES = [
    "inventory/inventory-E.json",
    "inventory/inventory-F.json",
    "inventory/inventory-U.json",
    "inventory/inventory-summary.json",
    "inventory/dictionary-provenance.json",
    "inventory/dictionary-schema-audit.json",
    "candidates-e.jsonl",
    "candidates-f.jsonl",
    "candidates-u.jsonl",
    "predictions-e-unique.jsonl",
    "predictions-e-longest.jsonl",
    "predictions-f-unique.jsonl",
    "predictions-f-longest.jsonl",
    "predictions-u-unique.jsonl",
    "predictions-u-longest.jsonl",
]
EXCLUDED = {"candidate_generation_ms", "selection_ms", "timing", "db_open_ms", "inventory_extraction_ms", "wall_ms", "build_ms", "index_memory_current_bytes", "index_memory_peak_bytes", "tokenization_ms", "peak_rss_kb"}


def semantic(value: Any) -> Any:
    if isinstance(value, dict):
        return {key: semantic(item) for key, item in value.items() if key not in EXCLUDED}
    if isinstance(value, list):
        return [semantic(item) for item in value]
    return value


def load(path: Path) -> Any:
    if path.suffix == ".jsonl":
        return [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines()]
    return json.loads(path.read_text(encoding="utf-8"))


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--run1", type=Path, required=True)
    parser.add_argument("--run2", type=Path, required=True)
    parser.add_argument("--out", type=Path, default=None)
    args = parser.parse_args()
    report = {
        "schema_version": "mwe-source-repeat-comparison-v1",
        "task": "MWE-SOURCE-UNIT-01",
        "files": {},
        "differences": [],
        "excluded_fields": sorted(EXCLUDED),
    }
    equal_all = True
    for relative in FILES:
        first = load(args.run1 / relative)
        second = load(args.run2 / relative)
        first_hash = sha256_bytes(canonical_json(semantic(first)))
        second_hash = sha256_bytes(canonical_json(semantic(second)))
        equal = first_hash == second_hash and first == second or semantic(first) == semantic(second)
        equal = semantic(first) == semantic(second)
        equal_all = equal_all and equal
        report["files"][relative] = {
            "semantic_equal": equal,
            "sha256_run1": first_hash,
            "sha256_run2": second_hash,
        }
        if not equal:
            report["differences"].append(relative)
    report["status"] = "IDENTICAL" if equal_all else "DIFFERENCES_PRESERVED"
    out = args.out or (args.run1.parent / "repeat-comparison.json")
    out.write_text(json.dumps(report, ensure_ascii=False, sort_keys=True, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"status": report["status"], "differences": len(report["differences"])}))
    return 0 if equal_all else 1


if __name__ == "__main__":
    raise SystemExit(main())
