#!/usr/bin/env python3
"""Adapter-specific validation for DICT-XS-DESKTOP-01 predictions.

The frozen prediction contract remains authoritative. This checker adds the
dict-xs-specific rules: source spans only, no machine translation or English
spans, one experiment ID per file, canonical model-input hashes, and prompt /
tokenized-input sidecar consistency.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import pathlib
import sys

PROJECT_DIR = pathlib.Path(__file__).resolve().parent
V2 = PROJECT_DIR.parent / "v2"
sys.path.insert(0, str(V2 / "tools"))

import validate_predictions as shared  # noqa: E402

EXPERIMENT_ID = "DICT-XS-DESKTOP-01"
DATASET = "lexical-eval-dev-v2"
EXPECTED_INPUT_SHA = "55745bd11ce77c4159ac5ec80e54ef6848baedd35bdb69965c42f31d718b3725"


def sha256_text(text: str) -> str:
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


def canonical_model_input(row: dict) -> dict:
    return {
        "sentence": row["sentence"],
        "tap": row["tap"],
        "given_span": row["given_span"],
    }


def canonical_hash(value: dict) -> str:
    return sha256_text(
        json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
    )


def load_jsonl(path: pathlib.Path) -> list[dict]:
    return [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines() if line.strip()]


def validate_record(
    record: dict,
    input_row: dict,
    sidecar: dict,
    line_hashes: dict[str, str],
) -> list[str]:
    case_id = record.get("case_id", "?")
    where = f"prediction {case_id}"
    errors = shared.validate_prediction(record, input_row, None)
    expected_mwe = (
        "NOT_APPLICABLE_GIVEN" if input_row["input_mode"] == "given_span" else "UNSCORED"
    )
    alignment = record.get("alignment") if isinstance(record.get("alignment"), dict) else {}
    scoring = alignment.get("scoring") if isinstance(alignment.get("scoring"), dict) else {}
    if record.get("experiment_id") != EXPERIMENT_ID:
        errors.append(f"{where}: experiment_id must be {EXPERIMENT_ID}")
    if record.get("machine_translation") is not None:
        errors.append(f"{where}: dict-xs must not produce machine_translation")
    if alignment.get("method") != "not_applicable":
        errors.append(f"{where}: alignment.method must be not_applicable")
    if alignment.get("target_en_span") is not None:
        errors.append(f"{where}: dict-xs must not produce target_en_span")
    if alignment.get("discovered_mwe_span") is not None:
        errors.append(f"{where}: dict-xs must not produce discovered_mwe_span")
    if alignment.get("target_coordinate_system") is not None:
        errors.append(f"{where}: dict-xs must not claim target coordinates")
    if alignment.get("evidence_status") != "NOT_APPLICABLE":
        errors.append(f"{where}: evidence_status must be NOT_APPLICABLE")
    if scoring.get("mwe_discovery") != expected_mwe:
        errors.append(f"{where}: mwe_discovery must be {expected_mwe}")
    if scoring.get("target_en_alignment") != "NOT_APPLICABLE":
        errors.append(f"{where}: target_en_alignment must be NOT_APPLICABLE")
    if not str(scoring.get("na_reason") or "").strip():
        errors.append(f"{where}: na_reason is required")
    extracted = record.get("extracted") if isinstance(record.get("extracted"), dict) else {}
    primary = extracted.get("primary")
    candidates = ([primary] if primary is not None else []) + list(extracted.get("alternatives") or [])
    for index, candidate in enumerate(candidates):
        if not isinstance(candidate, dict):
            errors.append(f"{where}: candidate {index} must be an object")
            continue
        if candidate.get("target_en_span") is not None:
            errors.append(f"{where}: candidate {index} has a fabricated English span")
        if candidate.get("source_mwe_span") is not None:
            errors.append(f"{where}: candidate {index} has a fabricated MWE span")
        if not str(candidate.get("translation") or "").strip():
            errors.append(f"{where}: candidate {index} has empty translation")
    input_block = record.get("input") if isinstance(record.get("input"), dict) else {}
    expected_model_input = canonical_hash(canonical_model_input(input_row))
    if input_block.get("input_sha256") != EXPECTED_INPUT_SHA:
        errors.append(f"{where}: input_sha256 mismatch")
    if input_block.get("case_sha256") != line_hashes.get(case_id):
        errors.append(f"{where}: case_sha256 mismatch")
    if input_block.get("model_input_sha256") != expected_model_input:
        errors.append(f"{where}: model_input_sha256 mismatch")
    if sidecar.get("case_id") != case_id:
        errors.append(f"{where}: sidecar case_id mismatch")
    if sidecar.get("model_input_sha256") != expected_model_input:
        errors.append(f"{where}: sidecar model_input_sha256 mismatch")
    if sidecar.get("case_sha256") != line_hashes.get(case_id):
        errors.append(f"{where}: sidecar case_sha256 mismatch")
    prompt_text = sidecar.get("prompt_text")
    if not isinstance(prompt_text, str) or not prompt_text:
        errors.append(f"{where}: sidecar prompt_text missing")
    elif sidecar.get("prompt_sha256") != sha256_text(prompt_text):
        errors.append(f"{where}: sidecar prompt_sha256 mismatch")
    input_ids = sidecar.get("input_ids")
    if not isinstance(input_ids, list) or not input_ids:
        errors.append(f"{where}: sidecar input_ids missing")
    else:
        expected_tokens = sha256_text(json.dumps(input_ids, separators=(",", ":")))
        if sidecar.get("tokenized_input_sha256") != expected_tokens:
            errors.append(f"{where}: sidecar tokenized_input_sha256 mismatch")
        if sidecar.get("token_count") != len(input_ids):
            errors.append(f"{where}: sidecar token_count mismatch")
    return errors


def validate_file(
    predictions_path: pathlib.Path,
    model_inputs_path: pathlib.Path,
    input_path: pathlib.Path,
    allow_subset: bool = False,
) -> tuple[list[str], dict]:
    inputs, line_hashes = shared.load_inputs(input_path)
    predictions = load_jsonl(predictions_path)
    sidecars = load_jsonl(model_inputs_path)
    errors: list[str] = []
    experiment_ids = {row.get("experiment_id") for row in predictions}
    if experiment_ids != {EXPERIMENT_ID}:
        errors.append(f"one experiment ID required: {sorted(experiment_ids)}")
    if len({row.get("case_id") for row in predictions}) != len(predictions):
        errors.append("duplicate case_id in predictions")
    sidecar_by_id = {row.get("case_id"): row for row in sidecars}
    if set(sidecar_by_id) != {row.get("case_id") for row in predictions}:
        errors.append("prediction/model-input case sets differ")
    for record in predictions:
        case_id = record.get("case_id")
        if case_id not in inputs:
            errors.append(f"unknown case_id {case_id}")
            continue
        sidecar = sidecar_by_id.get(case_id)
        if sidecar is None:
            errors.append(f"missing sidecar for {case_id}")
            continue
        errors.extend(validate_record(record, inputs[case_id], sidecar, line_hashes))
    if not allow_subset:
        if {row.get("case_id") for row in predictions} != set(inputs):
            errors.append("full run must emit all 120 case IDs")
    counts = {
        "cases": len(predictions),
        "status_counts": {
            status: sum(1 for row in predictions if row.get("status") == status)
            for status in ("OK", "ABSTAIN", "ERROR", "INVALID")
        },
        "experiment_ids": sorted(experiment_ids),
    }
    return errors, counts


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--predictions", type=pathlib.Path, default=PROJECT_DIR / "predictions.jsonl")
    parser.add_argument("--model-inputs", type=pathlib.Path, default=PROJECT_DIR / "model-inputs.jsonl")
    parser.add_argument("--input", type=pathlib.Path, default=PROJECT_DIR.parent / "v2" / "dev-input.jsonl")
    parser.add_argument("--allow-subset", action="store_true")
    args = parser.parse_args()
    errors, counts = validate_file(
        args.predictions, args.model_inputs, args.input, args.allow_subset
    )
    if errors:
        print("INVALID")
        for error in errors[:100]:
            print(" -", error)
        if len(errors) > 100:
            print(f" ... {len(errors) - 100} more")
        return 1
    print("OK")
    print(json.dumps(counts, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
