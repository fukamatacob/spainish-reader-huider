#!/usr/bin/env python3
"""Independent technical validation for MWE-SOURCE-UNIT-01 outputs."""

from __future__ import annotations

import argparse
import collections
import json
import sys
from pathlib import Path

from mwe_core import (
    DB_SHA256,
    InventoryIndex,
    MweError,
    candidate_status,
    check_span,
    load_inventory,
    select_longest,
    select_unique,
    sha256_bytes,
    tap_token_indices,
    tokenize,
)

BASE_DIR = Path(__file__).resolve().parent
CONFIGS = ("E", "F", "U")
SELECTORS = ("unique", "longest")


class Failure(AssertionError):
    pass


def require(condition: bool, message: str) -> None:
    if not condition:
        raise Failure(message)


def read_jsonl(path: Path):
    data = path.read_bytes()
    require(data.endswith(b"\n"), f"{path}: newline")
    lines = data.split(b"\n")[:-1]
    require(all(lines), f"{path}: empty line")
    return [json.loads(line) for line in lines]


def check_entry_provenance(entry: dict, config: str, label: str) -> None:
    require(entry["entry_id"].startswith(("E:", "F:")), f"{label}: entry id")
    require(entry["source_type"] in {"E", "F"}, f"{label}: source type")
    require(entry["surface"] and entry["tokens"], f"{label}: entry content")
    for field in ("source", "source_key"):
        require(field in entry and entry[field] is not None, f"{label}: {field}")
    if entry["source_type"] == "F":
        require(entry.get("uid") and entry.get("lexemes") and entry.get("senses"), f"{label}: F provenance")
        for lexeme in entry["lexemes"]:
            require(lexeme.get("uid") and lexeme.get("lemma") and lexeme.get("upos") and lexeme.get("source"), f"{label}: lexeme provenance")
        for sense in entry["senses"]:
            require(sense.get("uid") and "sense_index" in sense, f"{label}: sense provenance")
    else:
        require(entry.get("uid") and entry.get("expression_id") is not None, f"{label}: E provenance")


def entry_keys(entries):
    return [
        (
            entry["entry_id"],
            entry["source_type"],
            entry["surface"],
            tuple(entry["tokens"]),
            entry["lexical_token_count"],
        )
        for entry in entries
    ]


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--dir", type=Path, required=True)
    parser.add_argument(
        "--input",
        type=Path,
        default=BASE_DIR / "local-artifacts" / "input" / "input-tap-only.jsonl",
    )
    parser.add_argument(
        "--input-manifest",
        type=Path,
        default=BASE_DIR / "local-artifacts" / "input" / "input-manifest.json",
    )
    args = parser.parse_args()
    out = args.dir
    input_manifest = json.loads(args.input_manifest.read_text(encoding="utf-8"))
    rows = read_jsonl(args.input)
    require(len(rows) == 100, "input records")
    require(sha256_bytes(args.input.read_bytes()) == input_manifest["projection_sha256"], "input hash")
    require([row["case_id"] for row in rows] == sorted(row["case_id"] for row in rows), "input order")
    for row in rows:
        require(set(row) == {"case_id", "sentence", "tap"}, f"{row['case_id']}: input fields")
    require(input_manifest["given_span_retained"] is False, "input given_span flag")

    manifest = json.loads((out / "run-manifest.json").read_text(encoding="utf-8"))
    require(manifest["status"] == "OK", "run status")
    require(manifest["database"]["sha256"] == DB_SHA256, "DB hash")
    require(manifest["exhaustive_reference"] == "PASS", "exhaustive status")
    require(manifest["input"]["projection_sha256"] == input_manifest["projection_sha256"], "manifest input hash")

    indexes = {}
    for config in CONFIGS:
        entries, sequences = load_inventory(out / "inventory" / f"inventory-{config}.json")
        indexes[config] = InventoryIndex(entries, sequences)

    candidates_by_config = {}
    for config in CONFIGS:
        path = out / f"candidates-{config.lower()}.jsonl"
        records = read_jsonl(path)
        require(len(records) == 100, f"{config}: candidate records")
        require([record["case_id"] for record in records] == [row["case_id"] for row in rows], f"{config}: candidate order")
        candidates_by_config[config] = {record["case_id"]: record for record in records}

    selection_files = {}
    for config in CONFIGS:
        for selector in SELECTORS:
            path = out / f"predictions-{config.lower()}-{selector}.jsonl"
            records = read_jsonl(path)
            require(len(records) == 100, f"{config}/{selector}: record count")
            require([record["case_id"] for record in records] == [row["case_id"] for row in rows], f"{config}/{selector}: order")
            selection_files[(config, selector)] = {record["case_id"]: record for record in records}

    for row in rows:
        case_id = row["case_id"]
        check_span(row["sentence"], row["tap"], case_id)
        tokens = tokenize(row["sentence"])
        tap_start, tap_end = tap_token_indices(tokens, row["tap"])
        for config in CONFIGS:
            evidence = candidates_by_config[config][case_id]
            require(evidence["config"] == config, f"{case_id}/{config}: evidence config")
            require(evidence["sentence"] == row["sentence"], f"{case_id}/{config}: evidence sentence")
            require(evidence["tap"] == row["tap"], f"{case_id}/{config}: evidence tap")
            expected = indexes[config].generate(row["sentence"], tokens, tap_start, tap_end)
            actual = evidence["candidates"]
            require(len(actual) == len(expected), f"{case_id}/{config}: candidate count")
            for left, right in zip(actual, expected):
                require(left["start_utf16"] == right["start_utf16"], f"{case_id}/{config}: candidate start")
                require(left["end_utf16"] == right["end_utf16"], f"{case_id}/{config}: candidate end")
                require(left["surface"] == right["surface"], f"{case_id}/{config}: candidate surface")
                require(left["lexical_token_count"] == right["lexical_token_count"], f"{case_id}/{config}: lexical count")
                require(left["normalized_tokens"] == right["normalized_tokens"], f"{case_id}/{config}: tokens")
                require(entry_keys(left["entries"]) == entry_keys(right["entries"]), f"{case_id}/{config}: entries")
                for entry in left["entries"]:
                    check_entry_provenance(entry, config, f"{case_id}/{config}")
                require(left["lexical_token_count"] >= 2, f"{case_id}/{config}: short candidate")
                require(left["start_utf16"] <= row["tap"]["start_utf16"], f"{case_id}/{config}: tap start")
                require(left["end_utf16"] >= row["tap"]["end_utf16"], f"{case_id}/{config}: tap end")
                check_span(row["sentence"], {
                    "surface": left["surface"],
                    "start_utf16": left["start_utf16"],
                    "end_utf16": left["end_utf16"],
                }, f"{case_id}/{config}: candidate span")
                exhaustive = indexes[config].exhaustive(row["sentence"], tokens, tap_start, tap_end)
                require(
                    [(item["start_utf16"], item["end_utf16"], tuple(entry["entry_id"] for entry in item["entries"])) for item in expected]
                    == [(item["start_utf16"], item["end_utf16"], tuple(entry["entry_id"] for entry in item["entries"])) for item in exhaustive],
                    f"{case_id}/{config}: optimized/exhaustive mismatch",
                )
            status = candidate_status(expected)
            require(evidence["candidate_status"] == status, f"{case_id}/{config}: candidate status")
            require(evidence["candidate_count"] == len(expected), f"{case_id}/{config}: evidence count")
            require(evidence["distinct_span_count"] == len({(item["start_utf16"], item["end_utf16"]) for item in expected}), f"{case_id}/{config}: distinct spans")
            for selector, fn in (("unique", select_unique), ("longest", select_longest)):
                selected = fn(expected, row["tap"])
                prediction = selection_files[(config, selector)][case_id]
                require(prediction["config"] == config and prediction["selector"] == selector, f"{case_id}/{config}/{selector}: identity")
                require(prediction["candidate_status"] == status, f"{case_id}/{config}/{selector}: candidate status")
                require(prediction["candidate_count"] == len(expected), f"{case_id}/{config}/{selector}: candidate count")
                require(prediction["selection_status"] == selected["status"], f"{case_id}/{config}/{selector}: selection status")
                require(prediction["selected_span"] == selected["selected_span"], f"{case_id}/{config}/{selector}: selected span")
                require(prediction["selected_is_tap"] == selected["selected_is_tap"], f"{case_id}/{config}/{selector}: selected tap flag")
                require(prediction["candidate_generation_ms"] >= 0 and prediction["selection_ms"] >= 0, f"{case_id}/{config}/{selector}: timing")
                if selected["status"] == "TAP_ONLY":
                    require(prediction["selected_span"] == row["tap"], f"{case_id}/{config}/{selector}: tap fallback")
                if selected["status"] == "AMBIGUOUS":
                    require(prediction["selected_span"] == row["tap"], f"{case_id}/{config}/{selector}: ambiguous fallback")

    # Aggregate counts must match the run manifest.
    for config in CONFIGS:
        expected_status = dict(sorted(collections.Counter(
            candidate_status(record_candidates["candidates"])
            for record_candidates in candidates_by_config[config].values()
        ).items()))
        require(manifest["configs"][config]["candidate_status_counts"] == expected_status, f"{config}: manifest candidate counts")
        for selector in SELECTORS:
            expected_selection = dict(sorted(collections.Counter(
                record["selection_status"] for record in selection_files[(config, selector)].values()
            ).items()))
            key = f"{selector}_selection_status_counts"
            require(manifest["configs"][config][key] == expected_selection, f"{config}/{selector}: manifest selection counts")

    report = {
        "schema_version": "mwe-source-validation-v1",
        "task": "MWE-SOURCE-UNIT-01",
        "status": "OK",
        "database_sha256": DB_SHA256,
        "input_sha256": input_manifest["projection_sha256"],
        "records_per_config": 100,
        "records_per_selection_file": 100,
        "configs": CONFIGS,
        "selectors": SELECTORS,
        "candidate_status_counts": {
            config: dict(sorted(collections.Counter(
                candidate_status(record["candidates"]) for record in candidates_by_config[config].values()
            ).items()))
            for config in CONFIGS
        },
        "selection_status_counts": {
            f"{config}-{selector}": dict(sorted(collections.Counter(
                record["selection_status"] for record in selection_files[(config, selector)].values()
            ).items()))
            for config in CONFIGS for selector in SELECTORS
        },
        "optimized_exhaustive_agreement": "PASS",
        "no_gold": True,
        "no_mt_or_alignment": True,
    }
    (out / "validation.json").write_text(json.dumps(report, ensure_ascii=False, sort_keys=True, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report, ensure_ascii=False, sort_keys=True))
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except (Failure, MweError) as exc:
        print(f"VALIDATION FAILED: {exc}", file=sys.stderr)
        raise SystemExit(1)
