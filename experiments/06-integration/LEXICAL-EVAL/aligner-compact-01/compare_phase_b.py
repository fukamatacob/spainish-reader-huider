#!/usr/bin/env python3
"""Phase B FP32 ONNX functional parity against truncated PyTorch and accepted reference."""

from __future__ import annotations

import argparse
import json
from pathlib import Path

import numpy as np

from compact_common import (
    B_RAW_ALIGNMENTS,
    BASE_DIR,
    ONNX_FP32_RUN,
    TRUNCATED_RUN,
    accepted_result,
    load_accepted_predictions,
    read_jsonl,
    sha256_bytes,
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
    parser.add_argument("--pytorch", type=Path, default=TRUNCATED_RUN)
    parser.add_argument("--onnx", type=Path, default=ONNX_FP32_RUN)
    parser.add_argument("--out", type=Path, default=BASE_DIR / "phase-b-parity.json")
    parser.add_argument("--task", default="ALIGNER-COMPACT-01")
    parser.add_argument(
        "--tensor-out",
        type=Path,
        default=BASE_DIR / "local-artifacts/phase-b-tensor-differences.jsonl",
    )
    args = parser.parse_args()
    if sha256_bytes(B_RAW_ALIGNMENTS.read_bytes()) != B_RAW_ALIGNMENTS_SHA256:
        raise CompactError("accepted B raw-alignments hash changed")
    accepted_raw = {row["case_id"]: row for row in read_jsonl(B_RAW_ALIGNMENTS)}
    accepted_predictions = load_accepted_predictions()
    pytorch_inputs = {row["case_id"]: row for row in read_jsonl(args.pytorch / "model-inputs.jsonl")}
    onnx_inputs = {row["case_id"]: row for row in read_jsonl(args.onnx / "model-inputs.jsonl")}
    pytorch_raw = {row["case_id"]: row for row in read_jsonl(args.pytorch / "raw-alignments.jsonl")}
    onnx_raw = {row["case_id"]: row for row in read_jsonl(args.onnx / "raw-alignments.jsonl")}
    pytorch_predictions = load_predictions(args.pytorch)
    onnx_predictions = load_predictions(args.onnx)
    case_ids = sorted(pytorch_inputs)
    if len(case_ids) != 100:
        raise CompactError("expected 100 cases")

    failures = {
        "input_mismatches": [],
        "pair_mismatches": [],
        "accepted_pair_mismatches": [],
        "prediction_mismatches": [],
        "accepted_prediction_mismatches": [],
        "shape_mismatches": [],
    }
    for case_id in case_ids:
        for field in ("input_ids_sha256", "attention_mask_sha256", "token_type_ids_sha256", "sequence_length"):
            if pytorch_inputs[case_id][field] != onnx_inputs[case_id][field]:
                failures["input_mismatches"].append({"case_id": case_id, "field": field})
        for method in ("argmax", "itermax"):
            py_pairs = pytorch_raw[case_id]["methods"][method]["pairs"]
            onnx_pairs = onnx_raw[case_id]["methods"][method]["pairs"]
            accepted_pairs = accepted_raw[case_id]["methods"]["inter" if method == "argmax" else "itermax"]["pairs"]
            if py_pairs != onnx_pairs:
                failures["pair_mismatches"].append({"case_id": case_id, "method": method})
            if onnx_pairs != accepted_pairs:
                failures["accepted_pair_mismatches"].append({"case_id": case_id, "method": method})
            for policy in ("tap", "u_longest"):
                py_row = pytorch_predictions[(method, policy)].get(case_id)
                onnx_row = onnx_predictions[(method, policy)][case_id]
                accepted_row = accepted_predictions[(method, policy)][case_id]
                py_result = {key: py_row[key] for key in ("status", "target_en_span", "primary_translation", "abstention_reason")}
                onnx_result = {key: onnx_row[key] for key in ("status", "target_en_span", "primary_translation", "abstention_reason")}
                if py_result != onnx_result:
                    failures["prediction_mismatches"].append(
                        {"case_id": case_id, "method": method, "policy": policy}
                    )
                if onnx_result != accepted_result(accepted_row):
                    failures["accepted_prediction_mismatches"].append(
                        {"case_id": case_id, "method": method, "policy": policy}
                    )

    tensor_rows = []
    exact_cases = 0
    max_abs_overall = 0.0
    for case_id in case_ids:
        py = np.load(args.pytorch / "vectors" / f"{case_id}.npz")
        onnx = np.load(args.onnx / "vectors" / f"{case_id}.npz")
        row = {"case_id": case_id}
        case_exact = True
        for side in ("source", "target"):
            a, b = py[side], onnx[side]
            if a.shape != b.shape:
                failures["shape_mismatches"].append({"case_id": case_id, "side": side})
                case_exact = False
                continue
            diff = np.abs(a.astype(np.float64) - b.astype(np.float64))
            row[side] = {
                "max_abs_diff": float(diff.max()) if diff.size else 0.0,
                "mean_abs_diff": float(diff.mean()) if diff.size else 0.0,
                "exact_equal": bool(np.array_equal(a, b)),
            }
            max_abs_overall = max(max_abs_overall, row[side]["max_abs_diff"])
            case_exact = case_exact and row[side]["exact_equal"]
        if case_exact:
            exact_cases += 1
        tensor_rows.append(row)
    args.tensor_out.parent.mkdir(parents=True, exist_ok=True)
    args.tensor_out.write_text(
        "".join(json.dumps(row, ensure_ascii=False, sort_keys=True) + "\n" for row in tensor_rows),
        encoding="utf-8",
    )

    failure_count = sum(len(value) for value in failures.values())
    report = {
        "schema_version": "aligner-compact-phase-b-v1",
        "task": args.task,
        "phase": "B",
        "status": "PASS" if failure_count == 0 else "FAIL",
        "opset": 17,
        "input_identity": "PASS" if not failures["input_mismatches"] else "FAIL",
        "cases": len(case_ids),
        "pairs_compared": len(case_ids) * 2,
        "predictions_compared": len(case_ids) * 2 * 2,
        "onnx_vs_pytorch_pair_parity": f"{len(case_ids) * 2 - len(failures['pair_mismatches'])}/{len(case_ids) * 2}",
        "accepted_pair_parity": f"{len(case_ids) * 2 - len(failures['accepted_pair_mismatches'])}/{len(case_ids) * 2}",
        "onnx_vs_pytorch_extraction_parity": f"{len(case_ids) * 2 * 2 - len(failures['prediction_mismatches'])}/{len(case_ids) * 2 * 2}",
        "accepted_extraction_parity": f"{len(case_ids) * 2 * 2 - len(failures['accepted_prediction_mismatches'])}/{len(case_ids) * 2 * 2}",
        "tensor_comparison": {
            "cases": len(case_ids),
            "exact_cases": exact_cases,
            "shape_mismatches": len(failures["shape_mismatches"]),
            "max_abs_diff": max_abs_overall,
            "note": "FP32 tensor differences are reported separately; acceptance uses exact pairs and extraction",
        },
        "failures": failures,
    }
    args.out.write_text(json.dumps(report, ensure_ascii=False, sort_keys=True, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({
        "status": report["status"],
        "pairs": report["onnx_vs_pytorch_pair_parity"],
        "accepted_pairs": report["accepted_pair_parity"],
        "extractions": report["onnx_vs_pytorch_extraction_parity"],
        "accepted_extractions": report["accepted_extraction_parity"],
        "tensor_exact_cases": exact_cases,
        "max_abs_diff": max_abs_overall,
    }, sort_keys=True))
    return 0 if report["status"] == "PASS" else 2


if __name__ == "__main__":
    raise SystemExit(main())
