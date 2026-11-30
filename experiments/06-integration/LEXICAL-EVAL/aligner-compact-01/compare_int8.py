#!/usr/bin/env python3
"""Record exact INT8 differences from the FP32 ONNX reference, without quality labels."""

from __future__ import annotations

import argparse
import json
from pathlib import Path

from compact_common import (
    BASE_DIR,
    ONNX_FP32_RUN,
    ONNX_INT8_RUN,
    read_jsonl,
    sha256_bytes,
    canonical_json,
)
from compact_common import CompactError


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


def prediction_payload(row: dict) -> dict:
    return {
        key: row[key]
        for key in (
            "status",
            "target_en_span",
            "primary_translation",
            "abstention_reason",
            "linked_target_indices",
            "retained_target_indices",
        )
    }


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--fp32", type=Path, default=ONNX_FP32_RUN)
    parser.add_argument("--int8", type=Path, default=ONNX_INT8_RUN)
    parser.add_argument("--out", type=Path, default=BASE_DIR / "int8-differences.json")
    args = parser.parse_args()
    fp32_raw = {row["case_id"]: row for row in read_jsonl(args.fp32 / "raw-alignments.jsonl")}
    int8_raw = {row["case_id"]: row for row in read_jsonl(args.int8 / "raw-alignments.jsonl")}
    fp32_predictions = load_predictions(args.fp32)
    int8_predictions = load_predictions(args.int8)
    case_ids = sorted(fp32_raw)
    if set(int8_raw) != set(case_ids):
        raise CompactError("INT8 case set differs")
    pair_differences = []
    prediction_differences = []
    field_counts = {
        "pairs": 0,
        "status": 0,
        "target_en_span": 0,
        "primary_translation": 0,
        "abstention_reason": 0,
        "linked_target_indices": 0,
        "retained_target_indices": 0,
    }
    changed_cases = set()
    for case_id in case_ids:
        for method in ("argmax", "itermax"):
            a = fp32_raw[case_id]["methods"][method]["pairs"]
            b = int8_raw[case_id]["methods"][method]["pairs"]
            if a != b:
                pair_differences.append(
                    {
                        "case_id": case_id,
                        "method": method,
                        "fp32_pair_count": len(a),
                        "int8_pair_count": len(b),
                        "fp32_pairs_sha256": sha256_bytes(canonical_json(a)),
                        "int8_pairs_sha256": sha256_bytes(canonical_json(b)),
                        "same_pair_count": len(set(map(tuple, a)) & set(map(tuple, b))),
                    }
                )
                field_counts["pairs"] += 1
                changed_cases.add(case_id)
            for policy in ("tap", "u_longest"):
                left = fp32_predictions[(method, policy)][case_id]
                right = int8_predictions[(method, policy)][case_id]
                left_payload = prediction_payload(left)
                right_payload = prediction_payload(right)
                if left_payload == right_payload:
                    continue
                changed_fields = [key for key in left_payload if left_payload[key] != right_payload[key]]
                for field in changed_fields:
                    field_counts[field] += 1
                prediction_differences.append(
                    {
                        "case_id": case_id,
                        "method": method,
                        "policy": policy,
                        "changed_fields": changed_fields,
                        "fp32": left_payload,
                        "int8": right_payload,
                    }
                )
                changed_cases.add(case_id)
    local = BASE_DIR / "local-artifacts" / "int8-differences.jsonl"
    local.parent.mkdir(parents=True, exist_ok=True)
    local.write_text(
        "".join(json.dumps(row, ensure_ascii=False, sort_keys=True) + "\n" for row in prediction_differences),
        encoding="utf-8",
    )
    report = {
        "schema_version": "aligner-compact-int8-differences-v1",
        "task": "ALIGNER-COMPACT-01",
        "phase": "C",
        "status": "RECORDED",
        "policy": "differences are descriptive; no linguistic correctness labels",
        "cases": len(case_ids),
        "pairs_compared": len(case_ids) * 2,
        "predictions_compared": len(case_ids) * 2 * 2,
        "cases_with_any_difference": len(changed_cases),
        "pair_differences": len(pair_differences),
        "prediction_differences": len(prediction_differences),
        "field_change_counts": field_counts,
        "pair_difference_details": pair_differences,
        "prediction_difference_index": [
            {
                "case_id": row["case_id"],
                "method": row["method"],
                "policy": row["policy"],
                "changed_fields": row["changed_fields"],
            }
            for row in prediction_differences
        ],
        "prediction_difference_details": "local-only: local-artifacts/int8-differences.jsonl",
    }
    args.out.write_text(json.dumps(report, ensure_ascii=False, sort_keys=True, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({
        "status": "RECORDED",
        "cases_with_difference": len(changed_cases),
        "pair_differences": len(pair_differences),
        "prediction_differences": len(prediction_differences),
        "field_change_counts": field_counts,
    }, sort_keys=True))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
