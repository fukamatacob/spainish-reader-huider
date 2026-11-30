#!/usr/bin/env python3
"""Phase A parity: full FP32 vs exact 8-layer truncation."""

from __future__ import annotations

import argparse
import json
from pathlib import Path

import numpy as np

from compact_common import (
    B_RAW_ALIGNMENTS,
    BASE_DIR,
    FULL_RUN,
    INPUT_BUNDLE_SHA256,
    TRUNCATED_RUN,
    accepted_result,
    load_accepted_predictions,
    read_jsonl,
    sha256_bytes,
    canonical_json,
)
from compact_common import CompactError

B_RAW_ALIGNMENTS_SHA256 = "2cd8765075013bcde55cbf7be78545b10f505043f2f865481cb6cd4575fb6cb4"


def load_predictions(directory: Path) -> dict[tuple[str, str], dict[str, dict]]:
    result = {}
    for method in ("argmax", "itermax"):
        for policy in ("tap", "u_longest"):
            path = directory / f"predictions-{method}-{policy}.jsonl"
            rows = read_jsonl(path)
            if len(rows) != 100:
                raise CompactError(f"{path}: expected 100 records")
            result[(method, policy)] = {row["case_id"]: row for row in rows}
    return result


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--full", type=Path, default=FULL_RUN)
    parser.add_argument("--truncated", type=Path, default=TRUNCATED_RUN)
    parser.add_argument("--out", type=Path, default=BASE_DIR / "phase-a-parity.json")
    parser.add_argument("--task", default="ALIGNER-COMPACT-01")
    parser.add_argument(
        "--tensor-out",
        type=Path,
        default=BASE_DIR / "local-artifacts/phase-a-tensor-differences.jsonl",
    )
    args = parser.parse_args()

    if sha256_bytes(B_RAW_ALIGNMENTS.read_bytes()) != B_RAW_ALIGNMENTS_SHA256:
        raise CompactError("accepted B raw-alignments hash changed")
    accepted_raw = {row["case_id"]: row for row in read_jsonl(B_RAW_ALIGNMENTS)}
    accepted_predictions = load_accepted_predictions()
    full_inputs = {row["case_id"]: row for row in read_jsonl(args.full / "model-inputs.jsonl")}
    truncated_inputs = {row["case_id"]: row for row in read_jsonl(args.truncated / "model-inputs.jsonl")}
    full_raw = {row["case_id"]: row for row in read_jsonl(args.full / "raw-alignments.jsonl")}
    truncated_raw = {row["case_id"]: row for row in read_jsonl(args.truncated / "raw-alignments.jsonl")}
    full_predictions = load_predictions(args.full)
    truncated_predictions = load_predictions(args.truncated)

    case_ids = sorted(full_inputs)
    if len(case_ids) != 100:
        raise CompactError(f"expected 100 cases, got {len(case_ids)}")
    if set(truncated_inputs) != set(case_ids) or set(full_raw) != set(case_ids) or set(truncated_raw) != set(case_ids):
        raise CompactError("run case sets differ")

    input_mismatches = []
    pair_mismatches = []
    accepted_pair_mismatches = []
    prediction_mismatches = []
    accepted_prediction_mismatches = []
    truncation_flags = []
    for case_id in case_ids:
        full_input = full_inputs[case_id]
        truncated_input = truncated_inputs[case_id]
        for field in ("input_ids_sha256", "attention_mask_sha256", "token_type_ids_sha256", "sequence_length"):
            if full_input[field] != truncated_input[field]:
                input_mismatches.append({"case_id": case_id, "field": field})
        if full_input["truncated"] or truncated_input["truncated"]:
            truncation_flags.append(case_id)
        for method in ("argmax", "itermax"):
            full_pairs = full_raw[case_id]["methods"][method]["pairs"]
            truncated_pairs = truncated_raw[case_id]["methods"][method]["pairs"]
            accepted_pairs = accepted_raw[case_id]["methods"]["inter" if method == "argmax" else "itermax"]["pairs"]
            if full_pairs != truncated_pairs:
                pair_mismatches.append({"case_id": case_id, "method": method, "scope": "full_vs_truncated"})
            if full_pairs != accepted_pairs:
                accepted_pair_mismatches.append({"case_id": case_id, "method": method})
            for policy in ("tap", "u_longest"):
                full_row = full_predictions[(method, policy)].get(case_id)
                truncated_row = truncated_predictions[(method, policy)].get(case_id)
                accepted_row = accepted_predictions[(method, policy)].get(case_id)
                if full_row is None or truncated_row is None or accepted_row is None:
                    prediction_mismatches.append({"case_id": case_id, "method": method, "policy": policy, "scope": "missing"})
                    continue
                full_result = {key: full_row[key] for key in ("status", "target_en_span", "primary_translation", "abstention_reason")}
                truncated_result = {key: truncated_row[key] for key in ("status", "target_en_span", "primary_translation", "abstention_reason")}
                if full_result != truncated_result:
                    prediction_mismatches.append({"case_id": case_id, "method": method, "policy": policy, "scope": "full_vs_truncated"})
                if full_result != accepted_result(accepted_row):
                    accepted_prediction_mismatches.append({"case_id": case_id, "method": method, "policy": policy})

    tensor_rows = []
    shape_mismatches = []
    exact_cases = 0
    max_abs_overall = 0.0
    for case_id in case_ids:
        full_npz = np.load(args.full / "vectors" / f"{case_id}.npz")
        truncated_npz = np.load(args.truncated / "vectors" / f"{case_id}.npz")
        row = {"case_id": case_id}
        case_exact = True
        for side in ("source", "target"):
            a = full_npz[side]
            b = truncated_npz[side]
            if a.shape != b.shape:
                shape_mismatches.append({"case_id": case_id, "side": side, "full": list(a.shape), "truncated": list(b.shape)})
                case_exact = False
                continue
            diff = np.abs(a.astype(np.float64) - b.astype(np.float64))
            max_abs = float(diff.max()) if diff.size else 0.0
            mean_abs = float(diff.mean()) if diff.size else 0.0
            max_abs_overall = max(max_abs_overall, max_abs)
            exact = bool(np.array_equal(a, b))
            case_exact = case_exact and exact
            row[side] = {
                "shape": list(a.shape),
                "exact_equal": exact,
                "max_abs_diff": max_abs,
                "mean_abs_diff": mean_abs,
                "full_sha256": sha256_bytes(a.tobytes()),
                "truncated_sha256": sha256_bytes(b.tobytes()),
            }
        if case_exact:
            exact_cases += 1
        tensor_rows.append(row)
    args.tensor_out.parent.mkdir(parents=True, exist_ok=True)
    args.tensor_out.write_text(
        "".join(json.dumps(row, ensure_ascii=False, sort_keys=True) + "\n" for row in tensor_rows),
        encoding="utf-8",
    )

    failures = {
        "input_mismatches": input_mismatches,
        "pair_mismatches": pair_mismatches,
        "accepted_pair_mismatches": accepted_pair_mismatches,
        "prediction_mismatches": prediction_mismatches,
        "accepted_prediction_mismatches": accepted_prediction_mismatches,
        "shape_mismatches": shape_mismatches,
        "truncation_flags": truncation_flags,
    }
    failure_count = sum(len(value) for value in failures.values())
    report = {
        "schema_version": "aligner-compact-phase-a-v1",
        "task": args.task,
        "phase": "A",
        "status": "PASS" if failure_count == 0 else "FAIL",
        "input_bundle_sha256": INPUT_BUNDLE_SHA256,
        "cases": len(case_ids),
        "pairs_compared": len(case_ids) * 2,
        "predictions_compared": len(case_ids) * 2 * 2,
        "input_identity": "PASS" if not input_mismatches else "FAIL",
        "full_vs_truncated_pair_parity": f"{len(case_ids) * 2 - len(pair_mismatches)}/{len(case_ids) * 2}",
        "accepted_pair_parity": f"{len(case_ids) * 2 - len(accepted_pair_mismatches)}/{len(case_ids) * 2}",
        "full_vs_truncated_extraction_parity": f"{len(case_ids) * 2 * 2 - len(prediction_mismatches)}/{len(case_ids) * 2 * 2}",
        "accepted_extraction_parity": f"{len(case_ids) * 2 * 2 - len(accepted_prediction_mismatches)}/{len(case_ids) * 2 * 2}",
        "truncated_cases": len(truncation_flags),
        "tensor_comparison": {
            "cases": len(case_ids),
            "exact_cases": exact_cases,
            "shape_mismatches": len(shape_mismatches),
            "max_abs_diff": max_abs_overall,
            "note": "floating-point comparison only; parity acceptance uses exact pairs and extraction",
        },
        "failures": failures,
    }
    args.out.write_text(json.dumps(report, ensure_ascii=False, sort_keys=True, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({
        "status": report["status"],
        "cases": len(case_ids),
        "pairs": report["full_vs_truncated_pair_parity"],
        "accepted_pairs": report["accepted_pair_parity"],
        "extractions": report["full_vs_truncated_extraction_parity"],
        "accepted_extractions": report["accepted_extraction_parity"],
        "tensor_exact_cases": exact_cases,
        "max_abs_diff": max_abs_overall,
    }, sort_keys=True))
    return 0 if report["status"] == "PASS" else 2


if __name__ == "__main__":
    raise SystemExit(main())
