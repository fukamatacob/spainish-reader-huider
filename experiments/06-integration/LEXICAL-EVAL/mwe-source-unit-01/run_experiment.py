#!/usr/bin/env python3
"""Run E/F/U exact dictionary-backed candidate generation and two selectors."""

from __future__ import annotations

import argparse
import collections
import hashlib
import json
import math
import resource
import statistics
import subprocess
import sys
import time
import tracemalloc
from pathlib import Path
from typing import Any

from mwe_core import (
    DB_SHA256,
    EXPECTED_TAP_ONLY,
    InventoryIndex,
    MweError,
    canonical_json,
    candidate_status,
    check_span,
    load_inventory,
    load_tap_only,
    select_longest,
    select_unique,
    sha256_bytes,
    tokenize,
    tap_token_indices,
)

BASE_DIR = Path(__file__).resolve().parent


def peak_rss_kb() -> int:
    value = int(resource.getrusage(resource.RUSAGE_SELF).ru_maxrss)
    return value if sys.platform != "darwin" else value // 1024


def percentile(values: list[float], p: float) -> float:
    if not values:
        return 0.0
    ordered = sorted(values)
    return ordered[max(0, math.ceil(p / 100.0 * len(ordered)) - 1)]


def latency_stats(values: list[float]) -> dict[str, Any]:
    if not values:
        return {"count": 0}
    return {
        "count": len(values),
        "min": min(values),
        "p50": percentile(values, 50),
        "p95": percentile(values, 95),
        "max": max(values),
        "mean": statistics.fmean(values),
        "p95_method": "nearest-rank",
    }


def write_jsonl(path: Path, records: list[dict[str, Any]]) -> None:
    path.write_bytes(b"".join(canonical_json(record) + b"\n" for record in records))


def read_jsonl(path: Path) -> list[dict[str, Any]]:
    data = path.read_bytes()
    if not data.endswith(b"\n"):
        raise MweError(f"{path}: missing final newline")
    lines = data.split(b"\n")[:-1]
    if any(not line for line in lines):
        raise MweError(f"{path}: empty JSONL line")
    return [json.loads(line.decode("utf-8")) for line in lines]


def inventory_extraction(out_dir: Path) -> dict[str, Any]:
    inventory_dir = out_dir / "inventory"
    inventory_dir.mkdir(parents=True, exist_ok=True)
    command = [
        sys.executable,
        str(BASE_DIR / "extract_inventory.py"),
        "--out-dir",
        str(inventory_dir),
    ]
    started = time.perf_counter()
    result = subprocess.run(command, check=False, capture_output=True, text=True)
    elapsed_ms = (time.perf_counter() - started) * 1000.0
    (out_dir / "inventory-extraction.log").write_text(
        result.stdout + result.stderr, encoding="utf-8"
    )
    if result.returncode != 0:
        raise MweError(f"inventory extraction failed: {result.stderr.strip()}")
    summary = json.loads((inventory_dir / "inventory-summary.json").read_text(encoding="utf-8"))
    summary["wall_ms"] = round(elapsed_ms, 3)
    return summary


def compare_exhaustive(
    index: InventoryIndex,
    sentence: str,
    tokens: list,
    tap_start: int,
    tap_end: int,
    optimized: list[dict[str, Any]],
) -> bool:
    exhaustive = index.exhaustive(sentence, tokens, tap_start, tap_end)
    left = [(item["start_utf16"], item["end_utf16"], tuple(entry["entry_id"] for entry in item["entries"])) for item in optimized]
    right = [(item["start_utf16"], item["end_utf16"], tuple(entry["entry_id"] for entry in item["entries"])) for item in exhaustive]
    return left == right


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--input", type=Path, default=BASE_DIR / "local-artifacts" / "input" / "input-tap-only.jsonl")
    parser.add_argument("--input-manifest", type=Path, default=BASE_DIR / "local-artifacts" / "input" / "input-manifest.json")
    parser.add_argument("--out-dir", type=Path, default=BASE_DIR / "local-artifacts" / "run1")
    parser.add_argument("--run-label", default="run1")
    parser.add_argument("--skip-inventory", action="store_true")
    args = parser.parse_args()
    out_dir = args.out_dir
    out_dir.mkdir(parents=True, exist_ok=True)

    input_manifest = json.loads(args.input_manifest.read_text(encoding="utf-8"))
    rows = read_jsonl(args.input)
    if len(rows) != EXPECTED_TAP_ONLY:
        raise MweError(f"input records {len(rows)}")
    if sha256_bytes(args.input.read_bytes()) != input_manifest["projection_sha256"]:
        raise MweError("input projection hash changed")
    for row in rows:
        if set(row) != {"case_id", "sentence", "tap"}:
            raise MweError(f"{row.get('case_id')}: input projection fields")
        check_span(row["sentence"], row["tap"], row["case_id"])

    if args.skip_inventory:
        summary = json.loads((out_dir / "inventory" / "inventory-summary.json").read_text(encoding="utf-8"))
    else:
        summary = inventory_extraction(out_dir)
    inventory_dir = out_dir / "inventory"
    if summary["database"]["sha256"] != DB_SHA256:
        raise MweError("inventory database hash mismatch")

    configs = {}
    index_metrics = {}
    for config in ("E", "F", "U"):
        entries, sequences = load_inventory(inventory_dir / f"inventory-{config}.json")
        tracemalloc.start()
        baseline = tracemalloc.get_traced_memory()[0]
        started = time.perf_counter()
        index = InventoryIndex(entries, sequences)
        build_ms = (time.perf_counter() - started) * 1000.0
        current, peak = tracemalloc.get_traced_memory()
        tracemalloc.stop()
        configs[config] = index
        index_metrics[config] = {
            "entries": len(entries),
            "sequences": len(sequences),
            "nodes": index.node_count,
            "edges": index.edge_count,
            "max_tokens": index.max_tokens,
            "build_ms": round(build_ms, 3),
            "index_memory_current_bytes": current - baseline,
            "index_memory_peak_bytes": peak - baseline,
            "serialized_inventory_bytes": summary["inventory"][config]["serialized_bytes"],
        }

    predictions = {
        f"{config.lower()}-{selector}": []
        for config in ("E", "F", "U")
        for selector in ("unique", "longest")
    }
    evidence = {f"{config.lower()}": [] for config in ("E", "F", "U")}
    candidate_latency: dict[str, list[float]] = {config: [] for config in ("E", "F", "U")}
    selection_latency = {f"{config.lower()}-{selector}": [] for config in ("E", "F", "U") for selector in ("unique", "longest")}
    tokenization_latency = []
    candidate_status_counts = {config: collections.Counter() for config in ("E", "F", "U")}
    selection_status_counts = {key: collections.Counter() for key in predictions}
    candidates_per_case = {config: [] for config in ("E", "F", "U")}
    exhaustive_mismatches = []

    for row in rows:
        case_id = row["case_id"]
        prep_start = time.perf_counter()
        tokens = tokenize(row["sentence"])
        tap_start, tap_end = tap_token_indices(tokens, row["tap"])
        tokenization_ms = (time.perf_counter() - prep_start) * 1000.0
        tokenization_latency.append(tokenization_ms)
        per_config = {}
        generation_ms_by_config = {}
        for config in ("E", "F", "U"):
            started = time.perf_counter()
            candidates = configs[config].generate(row["sentence"], tokens, tap_start, tap_end)
            matching_ms = (time.perf_counter() - started) * 1000.0
            generation_ms = tokenization_ms + matching_ms
            generation_ms_by_config[config] = generation_ms
            candidate_latency[config].append(generation_ms)
            status = candidate_status(candidates)
            candidate_status_counts[config][status] += 1
            candidates_per_case[config].append(len(candidates))
            per_config[config] = candidates
            evidence[config.lower()].append(
                {
                    "case_id": case_id,
                    "config": config,
                    "sentence": row["sentence"],
                    "tap": row["tap"],
                    "candidate_status": status,
                    "candidate_count": len(candidates),
                    "distinct_span_count": len({(item["start_utf16"], item["end_utf16"]) for item in candidates}),
                    "candidate_generation_ms": round(generation_ms, 3),
                    "candidates": candidates,
                }
            )
            if not compare_exhaustive(configs[config], row["sentence"], tokens, tap_start, tap_end, candidates):
                exhaustive_mismatches.append({"case_id": case_id, "config": config})

        for config in ("E", "F", "U"):
            for selector, fn in (("unique", select_unique), ("longest", select_longest)):
                started = time.perf_counter()
                selected = fn(per_config[config], row["tap"])
                selected_ms = (time.perf_counter() - started) * 1000.0
                key = f"{config.lower()}-{selector}"
                selection_latency[key].append(selected_ms)
                selection_status_counts[key][selected["status"]] += 1
                candidates = per_config[config]
                selected_span = selected["selected_span"]
                selected_lexical = 1
                if not selected["selected_is_tap"]:
                    selected_lexical = max(
                        item["lexical_token_count"]
                        for item in candidates
                        if item["start_utf16"] == selected_span["start_utf16"]
                        and item["end_utf16"] == selected_span["end_utf16"]
                    )
                predictions[key].append(
                    {
                        "case_id": case_id,
                        "config": config,
                        "selector": selector,
                        "tap": row["tap"],
                        "candidate_status": candidate_status(candidates),
                        "candidate_count": len(candidates),
                        "distinct_span_count": len({(item["start_utf16"], item["end_utf16"]) for item in candidates}),
                        "selection_status": selected["status"],
                        "selected_span": selected_span,
                        "selected_is_tap": selected["selected_is_tap"],
                        "selected_lexical_token_count": selected_lexical,
                        "candidate_generation_ms": round(generation_ms_by_config[config], 3),
                        "selection_ms": round(selected_ms, 3),
                    }
                )

    if exhaustive_mismatches:
        (out_dir / "exhaustive-mismatch.json").write_text(
            json.dumps({"status": "FAIL", "mismatches": exhaustive_mismatches}, indent=2) + "\n",
            encoding="utf-8",
        )
        raise MweError(f"exhaustive mismatch on {len(exhaustive_mismatches)} case/configs")

    output_hashes = {}
    for key, records in predictions.items():
        path = out_dir / f"predictions-{key}.jsonl"
        write_jsonl(path, records)
        output_hashes[path.name] = sha256_bytes(path.read_bytes())
    for config, records in evidence.items():
        path = out_dir / f"candidates-{config}.jsonl"
        write_jsonl(path, records)
        output_hashes[path.name] = sha256_bytes(path.read_bytes())

    config_metrics = {}
    for config in ("E", "F", "U"):
        config_metrics[config] = {
            "candidate_status_counts": dict(sorted(candidate_status_counts[config].items())),
            "candidates_per_case": latency_stats([float(value) for value in candidates_per_case[config]]),
            "max_candidates_per_case": max(candidates_per_case[config]) if candidates_per_case[config] else 0,
            "candidate_generation_ms": latency_stats(candidate_latency[config]),
            "unique_selection_status_counts": dict(sorted(selection_status_counts[f"{config.lower()}-unique"].items())),
            "longest_selection_status_counts": dict(sorted(selection_status_counts[f"{config.lower()}-longest"].items())),
            "unique_selection_ms": latency_stats(selection_latency[f"{config.lower()}-unique"]),
            "longest_selection_ms": latency_stats(selection_latency[f"{config.lower()}-longest"]),
        }

    manifest = {
        "schema_version": "mwe-source-run-manifest-v1",
        "task": "MWE-SOURCE-UNIT-01",
        "run_label": args.run_label,
        "status": "OK",
        "database": summary["database"],
        "input": {
            "source_sha256": input_manifest["source_input_sha256"],
            "projection_sha256": input_manifest["projection_sha256"],
            "projection_bytes": input_manifest["projection_bytes"],
            "records": len(rows),
        },
        "inventory": summary["inventory"],
        "inventory_filters": summary["filters"],
        "inventory_timing": summary["timing"],
        "index": index_metrics,
        "configs": config_metrics,
        "exhaustive_reference": "PASS",
        "tokenization_ms": latency_stats(tokenization_latency),
        "peak_rss_kb": peak_rss_kb(),
        "outputs": output_hashes,
        "no_gold": True,
        "no_mt_or_alignment": True,
        "notes": [
            "Candidate generation latency includes one sentence tokenization plus exact matching for the config; tokenization is shared and counted per config.",
            "Selection latency is measured separately for UNIQUE and LONGEST.",
            "Index memory is measured with tracemalloc during construction; serialized inventory size is the JSON inventory file size.",
        ],
    }
    (out_dir / "run-manifest.json").write_text(
        json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    print(
        json.dumps(
            {
                "status": "OK",
                "run_label": args.run_label,
                "records": len(rows),
                "configs": {config: config_metrics[config]["candidate_status_counts"] for config in ("E", "F", "U")},
                "peak_rss_kb": manifest["peak_rss_kb"],
                "out_dir": str(out_dir),
            },
            ensure_ascii=False,
            sort_keys=True,
        )
    )
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except MweError as exc:
        print(f"BLOCKED: {exc}", file=sys.stderr)
        raise SystemExit(2)
