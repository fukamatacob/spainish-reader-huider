#!/usr/bin/env python3
"""Compare two final end-to-end runs and raw HTML probe evidence."""

from __future__ import annotations

import argparse
import json
from pathlib import Path
from typing import Any

from e2e_core import POLICIES, canonical_json, read_jsonl, sha256_bytes

METHODS = ("native", "html", "argmax", "itermax")
TIMING_FIELDS = {"timing", "latency_ms", "memory", "probe_total_ms", "translate_ms", "total_ms", "model_load_ms", "probe_wall_ms", "peak_rss_kb", "warmup_translate_ms", "warmup_total_ms", "raw_probe_case_sha256", "html_probe_results_sha256"}


def semantic(value: Any) -> Any:
    if isinstance(value, dict):
        return {
            key: semantic(item)
            for key, item in value.items()
            if key not in TIMING_FIELDS and key not in {"evidence_hashes"}
        } | (
            {"evidence_hashes": {k: v for k, v in value.get("evidence_hashes", {}).items() if k not in {"html_probe_case_sha256", "html_probe_results_sha256"}}}
            if isinstance(value.get("evidence_hashes"), dict)
            else {}
        )
    if isinstance(value, list):
        return [semantic(item) for item in value]
    return value


def compare_jsonl(first: Path, second: Path) -> tuple[bool, str, str]:
    a = read_jsonl(first)
    b = read_jsonl(second)
    ha = sha256_bytes(canonical_json([semantic(item) for item in a]))
    hb = sha256_bytes(canonical_json([semantic(item) for item in b]))
    return a == b or semantic(a) == semantic(b), ha, hb


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--run1", type=Path, required=True)
    parser.add_argument("--run2", type=Path, required=True)
    parser.add_argument("--html-probes1", type=Path, required=True)
    parser.add_argument("--html-probes2", type=Path, required=True)
    parser.add_argument("--out", type=Path, default=None)
    args = parser.parse_args()
    files = [f"predictions-{method}-{policy}.jsonl" for method in METHODS for policy in POLICIES]
    report = {
        "schema_version": "mwe-e2e-repeat-comparison-v1",
        "task": "MWE-SOURCE-UNIT-02",
        "files": {},
        "html_probe_files": {},
        "differences": [],
        "excluded_fields": sorted(TIMING_FIELDS),
    }
    equal_all = True
    for name in files:
        equal, ha, hb = compare_jsonl(args.run1 / name, args.run2 / name)
        equal_all = equal_all and equal
        report["files"][name] = {"semantic_equal": equal, "sha256_run1": ha, "sha256_run2": hb}
        if not equal:
            report["differences"].append(name)
    for name in ("raw-probe.jsonl", "html-probe-results.jsonl"):
        equal, ha, hb = compare_jsonl(args.html_probes1 / name, args.html_probes2 / name)
        equal_all = equal_all and equal
        report["html_probe_files"][name] = {"semantic_equal": equal, "sha256_run1": ha, "sha256_run2": hb}
        if not equal:
            report["differences"].append(f"html-probes/{name}")
    report["status"] = "IDENTICAL" if equal_all else "DIFFERENCES_PRESERVED"
    out = args.out or (args.run1.parent / "repeat-comparison.json")
    out.write_text(json.dumps(report, ensure_ascii=False, sort_keys=True, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"status": report["status"], "differences": len(report["differences"])}))
    return 0 if equal_all else 1


if __name__ == "__main__":
    raise SystemExit(main())
