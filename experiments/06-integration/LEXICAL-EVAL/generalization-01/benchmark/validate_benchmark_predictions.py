#!/usr/bin/env python3
"""Technical validation for the four frozen B prediction files. No gold."""

from __future__ import annotations

import argparse
import collections
import json
import sys
from pathlib import Path
from typing import Any

from benchmark_common import (
    DATASET,
    EXPECTED_IDS,
    INPUT_SHA256,
    METHOD_FILES,
    METHOD_IDS,
    check_span,
    read_jsonl,
    sha256_bytes,
    validate_input,
    validate_mt_only,
)

BASE_DIR = Path(__file__).resolve().parent
DEFAULT_INPUT = BASE_DIR.parent / "local-artifacts" / "final" / "generalization-input.jsonl"
ALLOWED_STATUS = {"OK", "ABSTAIN", "ERROR", "INVALID"}
METHODS = {
    "native": "bergamot_native",
    "html": "bergamot_html_projection",
    "argmax": "simalign_argmax",
    "itermax": "simalign_itermax",
}


class Failure(AssertionError):
    pass


def require(condition: bool, message: str) -> None:
    if not condition:
        raise Failure(message)


def check_target_span(text: str, span: Any, label: str) -> None:
    check_span(text, span, label)


def check_status(record: dict[str, Any], label: str) -> None:
    status = record["status"]
    require(status in ALLOWED_STATUS, f"{label}: status {status}")
    require(record["extracted"]["alternatives"] == [], f"{label}: alternatives")
    require(record["alignment"]["discovered_mwe_span"] is None, f"{label}: discovered MWE")
    if status == "OK":
        require(record["error"] is None, f"{label}: OK error")
        require(record["extracted"]["primary"] is not None, f"{label}: OK primary")
        require(record["alignment"]["target_en_span"] is not None, f"{label}: OK target")
        require(
            record["machine_translation"]["extracted_target_spans"]
            == [record["alignment"]["target_en_span"]],
            f"{label}: extracted target spans",
        )
    elif status == "ABSTAIN":
        require(record["error"] is None, f"{label}: ABSTAIN error")
        require(record["extracted"]["primary"] is None, f"{label}: ABSTAIN primary")
        require(record["alignment"]["target_en_span"] is None, f"{label}: ABSTAIN target")
        require(record["machine_translation"]["extracted_target_spans"] == [], f"{label}: ABSTAIN spans")
    else:
        require(record["error"] is not None, f"{label}: {status} error")
        require(record["extracted"]["primary"] is None, f"{label}: {status} primary")
        require(record["alignment"]["target_en_span"] is None, f"{label}: {status} target")


def check_native_raw(record: dict[str, Any], label: str) -> None:
    raw = record["machine_translation"]["raw_alignment"]
    require(isinstance(raw, dict), f"{label}: native raw alignment")
    require(raw.get("format") == "bergamot-soft-alignment-v1", f"{label}: native format")
    for sentence in raw.get("sentences", []):
        matrix = sentence["matrix"]
        sources = sentence["source_tokens"]
        targets = sentence["target_tokens"]
        require(len(matrix) == len(targets), f"{label}: native matrix rows")
        require(all(len(row) == len(sources) for row in matrix), f"{label}: native matrix cols")
        require(all(isinstance(value, (int, float)) for row in matrix for value in row), f"{label}: native values")


def check_html_raw(record: dict[str, Any], label: str) -> None:
    require(record["machine_translation"]["raw_alignment"] is None, f"{label}: html alignment")
    projection = record["machine_translation"]["html_projection"]
    require(isinstance(projection, str), f"{label}: html projection")
    require("<em>" in projection and "</em>" in projection, f"{label}: html tags")


def check_simalign_raw(record: dict[str, Any], label: str) -> None:
    raw = record["machine_translation"]["raw_alignment"]
    require(isinstance(raw, dict), f"{label}: simalign raw")
    require(raw.get("aligner") == "simalign", f"{label}: aligner")
    pairs = raw.get("pairs", [])
    require(pairs == raw.get("all_pairs"), f"{label}: pair copies")
    sources = raw.get("source_tokens", [])
    targets = raw.get("target_tokens", [])
    for pair in pairs:
        require(isinstance(pair, list) and len(pair) == 2, f"{label}: pair shape")
        require(0 <= pair[0] < len(sources), f"{label}: source index")
        require(0 <= pair[1] < len(targets), f"{label}: target index")
    for table, name in ((sources, "source"), (targets, "target")):
        require(len(table) > 0, f"{label}: {name} tokens")
        for index, token in enumerate(table):
            require(token["index"] == index, f"{label}: {name} token index")
            require(token["start_utf16"] < token["end_utf16"], f"{label}: {name} token range")


def check_record(
    record: dict[str, Any],
    expected_id: str,
    method: str,
    input_row: dict[str, Any],
    input_bundle: dict[str, Any],
    mt_row: dict[str, Any],
) -> None:
    label = f"{method}/{expected_id}"
    require(record.get("case_id") == expected_id, f"{label}: case ID")
    require(record.get("schema_version") == "generalization-prediction-v1", f"{label}: schema")
    require(record.get("experiment_id") == METHOD_IDS[method], f"{label}: experiment ID")
    require(record.get("benchmark", {}).get("dataset") == DATASET, f"{label}: benchmark dataset")
    require(record.get("benchmark", {}).get("method") == method, f"{label}: benchmark method")
    require(record["input"]["dataset"] == DATASET, f"{label}: input dataset")
    require(record["input"]["input_mode"] == input_row["input_mode"], f"{label}: input mode")
    require(record["input"]["input_sha256"] == INPUT_SHA256, f"{label}: input hash")
    require(record["input"].get("benchmark_input_sha256") == INPUT_SHA256, f"{label}: benchmark input hash")
    require(record["input"]["case_sha256"] == input_bundle["line_hashes"][expected_id], f"{label}: case hash")
    require(record["input"].get("benchmark_case_sha256") == input_bundle["line_hashes"][expected_id], f"{label}: benchmark case hash")
    require(
        record["input"]["model_input_sha256"] == input_bundle["model_hashes"][expected_id],
        f"{label}: model input hash",
    )
    require(record["machine_translation"]["text"] == mt_row["mt_text"], f"{label}: MT text")
    require(record["machine_translation"]["sha256"] == mt_row["mt_sha256"], f"{label}: MT hash")
    require("mt_provenance" in record["machine_translation"], f"{label}: MT provenance")
    require(record["alignment"]["method"] == METHODS[method], f"{label}: alignment method")
    require(record["alignment"]["source_kind"] == ("tap" if input_row["input_mode"] == "tap_only" else "given_span"), f"{label}: source kind")
    expected_source = input_row["tap"] if input_row["input_mode"] == "tap_only" else input_row["given_span"]
    actual_source = record["alignment"]["source_span"]
    require(actual_source["surface"] == expected_source["surface"], f"{label}: source surface")
    require(actual_source["start"] == expected_source["start_utf16"], f"{label}: source start")
    require(actual_source["end"] == expected_source["end_utf16"], f"{label}: source end")
    check_target_span(input_row["sentence"], expected_source, f"{label}: source span text")
    check_status(record, label)
    if record["status"] == "OK":
        target = record["alignment"]["target_en_span"]
        check_target_span(record["machine_translation"]["text"], target, f"{label}: target span")
        require(
            record["extracted"]["primary"]["target_en_span"] == target,
            f"{label}: primary target",
        )
    require(isinstance(record["latency_ms"], (int, float)) and record["latency_ms"] >= 0, f"{label}: latency")
    require(isinstance(record["memory"]["peak_rss_kb"], int) and record["memory"]["peak_rss_kb"] >= 0, f"{label}: memory")
    if record["status"] in {"OK", "ABSTAIN"}:
        if method == "native":
            check_native_raw(record, label)
        elif method == "html":
            check_html_raw(record, label)
        else:
            check_simalign_raw(record, label)
    else:
        require(record["machine_translation"]["raw_alignment"] is None, f"{label}: failed raw alignment")


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--dir", type=Path, required=True)
    parser.add_argument("--input", type=Path, default=DEFAULT_INPUT)
    args = parser.parse_args()

    input_bundle = validate_input(args.input)
    input_by_id = {row["case_id"]: row for row in input_bundle["rows"]}
    mt_only_sha = sha256_bytes((args.dir / "b1" / "mt-only.jsonl").read_bytes())
    mt_rows = validate_mt_only(args.dir / "b1" / "mt-only.jsonl", input_bundle)
    mt_by_id = {row["case_id"]: row for row in mt_rows}

    predictions: dict[str, dict[str, dict[str, Any]]] = {}
    for method, filename in METHOD_FILES.items():
        path = args.dir / ("b1" if method in {"native", "html"} else "b2") / filename
        rows = read_jsonl(path)
        require(len(rows) == 120, f"{method}: record count")
        require([row.get("case_id") for row in rows] == EXPECTED_IDS, f"{method}: IDs/order")
        require(len({row.get("case_id") for row in rows}) == 120, f"{method}: duplicate IDs")
        predictions[method] = {row["case_id"]: row for row in rows}
        for row in rows:
            check_record(
                row,
                row["case_id"],
                method,
                input_by_id[row["case_id"]],
                input_bundle,
                mt_by_id[row["case_id"]],
            )
            require(
                row["machine_translation"]["mt_provenance"]["source_file_sha256"] == mt_only_sha,
                f"{method}/{row['case_id']}: MT provenance hash",
            )

    # Cross-method MT identity and pair identity.
    for case_id in EXPECTED_IDS:
        mt = predictions["native"][case_id]["machine_translation"]
        for method in METHOD_FILES:
            other = predictions[method][case_id]["machine_translation"]
            require(other["text"] == mt["text"], f"{case_id}: MT text differs across methods")
            require(other["sha256"] == mt["sha256"], f"{case_id}: MT hash differs across methods")
    groups: dict[str, list[dict[str, Any]]] = collections.defaultdict(list)
    for case_id in EXPECTED_IDS:
        groups[input_by_id[case_id]["sentence"]].append(predictions["native"][case_id])
    for sentence, group in groups.items():
        if len(group) == 2:
            require(group[0]["machine_translation"]["text"] == group[1]["machine_translation"]["text"], "pair MT text")
            require(group[0]["machine_translation"]["sha256"] == group[1]["machine_translation"]["sha256"], "pair MT hash")

    sidecars = {
        "b1/raw-probe.jsonl": 121,
        "b1/model-inputs.jsonl": 120,
        "b2/raw-alignments.jsonl": 120,
        "b2/model-inputs.jsonl": 120,
    }
    sidecar_counts = {}
    for relative, expected in sidecars.items():
        count = len(read_jsonl(args.dir / relative))
        require(count == expected, f"{relative}: count {count} != {expected}")
        sidecar_counts[relative] = count
    status_counts = {
        method: dict(sorted(collections.Counter(row["status"] for row in predictions[method].values()).items()))
        for method in METHOD_FILES
    }
    report = {
        "schema_version": "generalization-benchmark-validation-v1",
        "benchmark": "GENERALIZATION-01-B",
        "dataset": DATASET,
        "status": "OK",
        "input_sha256": INPUT_SHA256,
        "records_per_method": 120,
        "total_records": 480,
        "mt_identity": "PASS",
        "pair_mt_identity": "PASS",
        "status_counts": status_counts,
        "sidecar_counts": sidecar_counts,
        "no_gold_read": True,
        "no_linguistic_scoring": True,
    }
    (args.dir / "validation.json").write_text(
        json.dumps(report, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps(report, ensure_ascii=False, sort_keys=True))
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except Failure as exc:
        print(f"VALIDATION FAILED: {exc}", file=sys.stderr)
        sys.exit(1)
