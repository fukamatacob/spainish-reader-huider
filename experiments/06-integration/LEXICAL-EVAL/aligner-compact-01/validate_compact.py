#!/usr/bin/env python3
"""Independent validation of all ALIGNER-COMPACT-01 outputs."""

from __future__ import annotations

import json
from pathlib import Path

from compact_common import (
    BASE_DIR,
    INPUT_BUNDLE,
    INPUT_BUNDLE_SHA256,
    LOCAL,
    ONNX_FP32_MODEL,
    ONNX_INT8_MODEL,
    MODEL_SHA256,
    accepted_result,
    load_accepted_predictions,
    read_jsonl,
    sha256_file,
)
from compact_common import CompactError
from simalign_core import parse_source_span, tokenize, utf16_slice

CONFIGS = {
    "full": LOCAL / "runs/full",
    "truncated": LOCAL / "runs/truncated",
    "onnx_fp32": LOCAL / "runs/onnx_fp32",
    "onnx_int8": LOCAL / "runs/onnx_int8",
}
ACCEPTED_CONFIGS = {"full", "truncated", "onnx_fp32"}


def main() -> int:
    if sha256_file(INPUT_BUNDLE) != INPUT_BUNDLE_SHA256:
        raise CompactError("input bundle hash")
    rows = read_jsonl(INPUT_BUNDLE)
    by_id = {row["case_id"]: row for row in rows}
    if len(rows) != 100 or len(by_id) != 100:
        raise CompactError("input bundle case count")
    accepted = load_accepted_predictions()
    errors = []
    counts = {}
    status_counts = {}
    for configuration, directory in CONFIGS.items():
        manifest = json.loads((directory / "run-manifest.json").read_text(encoding="utf-8"))
        if manifest["configuration"] != configuration or manifest["status"] != "COMPLETE":
            errors.append(f"{configuration}: run manifest status")
        if manifest["cases"] != 100 or manifest["predictions"] != 400:
            errors.append(f"{configuration}: run counts")
        for method in ("argmax", "itermax"):
            for policy in ("tap", "u_longest"):
                path = directory / f"predictions-{method}-{policy}.jsonl"
                records = read_jsonl(path)
                if len(records) != 100:
                    errors.append(f"{configuration}/{method}/{policy}: record count")
                if [row["case_id"] for row in records] != [row["case_id"] for row in rows]:
                    errors.append(f"{configuration}/{method}/{policy}: case order")
                for record in records:
                    case = by_id.get(record["case_id"])
                    if case is None:
                        errors.append(f"{configuration}/{method}/{policy}: unknown case")
                        continue
                    if record["configuration"] != configuration or record["method"] != method or record["policy"] != policy:
                        errors.append(f"{configuration}/{method}/{policy}: labels")
                    expected_span = case["tap"] if policy == "tap" else case["u_longest_span"]
                    if record["selected_source_span"] != expected_span:
                        errors.append(f"{case['case_id']}/{configuration}/{method}/{policy}: source span")
                    try:
                        parse_source_span(case["sentence"], record["selected_source_span"], "selected")
                    except Exception as exc:
                        errors.append(f"{case['case_id']}/{configuration}/{method}/{policy}: {exc}")
                    if not (
                        record["selected_source_span"]["start_utf16"] <= case["tap"]["start_utf16"]
                        and record["selected_source_span"]["end_utf16"] >= case["tap"]["end_utf16"]
                    ):
                        errors.append(f"{case['case_id']}/{configuration}/{method}/{policy}: tap containment")
                    if record["status"] == "OK":
                        if record["target_en_span"] is None or record["primary_translation"] is None:
                            errors.append(f"{case['case_id']}/{configuration}/{method}/{policy}: OK null")
                        else:
                            target = record["target_en_span"]
                            if set(target) != {"surface", "start", "end"}:
                                errors.append(f"{case['case_id']}/{configuration}/{method}/{policy}: target keys")
                            elif utf16_slice(case["mt_text"], target["start"], target["end"]) != target["surface"]:
                                errors.append(f"{case['case_id']}/{configuration}/{method}/{policy}: target slice")
                            elif record["primary_translation"] != target["surface"]:
                                errors.append(f"{case['case_id']}/{configuration}/{method}/{policy}: primary")
                        if record["abstention_reason"] is not None:
                            errors.append(f"{case['case_id']}/{configuration}/{method}/{policy}: OK reason")
                    elif record["status"] == "ABSTAIN":
                        if record["target_en_span"] is not None or record["primary_translation"] is not None:
                            errors.append(f"{case['case_id']}/{configuration}/{method}/{policy}: ABSTAIN values")
                        if not isinstance(record["abstention_reason"], str) or not record["abstention_reason"]:
                            errors.append(f"{case['case_id']}/{configuration}/{method}/{policy}: ABSTAIN reason")
                    else:
                        errors.append(f"{case['case_id']}/{configuration}/{method}/{policy}: status")
                    if configuration in ACCEPTED_CONFIGS:
                        expected = accepted_result(accepted[(method, policy)][record["case_id"]])
                        actual = {key: record[key] for key in ("status", "target_en_span", "primary_translation", "abstention_reason")}
                        if actual != expected:
                            errors.append(f"{case['case_id']}/{configuration}/{method}/{policy}: accepted parity")
                    key = f"{configuration}-{method}-{policy}-{record['status']}"
                    status_counts[key] = status_counts.get(key, 0) + 1
                    counts[configuration] = counts.get(configuration, 0) + 1
        if set(counts) and any(value % 400 != 0 for value in counts.values()):
            errors.append("prediction count not divisible by 400")

    truncated = json.loads((LOCAL / "model/truncated-manifest.json").read_text(encoding="utf-8"))
    if truncated["derived_model"]["retained_encoder_layers"] != 8:
        errors.append("truncated model layer count")
    if truncated["derived_model"]["retained_parameter_count"] <= 0:
        errors.append("truncated model parameter count")
    if "tensor_identity" not in truncated["derived_model"]:
        errors.append("truncated tensor identity")
    onnx_fp32 = json.loads((LOCAL / "model/onnx-fp32-manifest.json").read_text(encoding="utf-8"))
    if onnx_fp32["opset"] != 17 or onnx_fp32["checker"] != "PASS":
        errors.append("ONNX FP32 checker/opset")
    output_shape = onnx_fp32["graph"]["outputs"][0]["shape"]
    if output_shape != ["batch", "sequence", 768]:
        errors.append(f"ONNX output shape {output_shape}")
    int8 = json.loads((LOCAL / "model/onnx-int8-manifest.json").read_text(encoding="utf-8"))
    if int8["config"]["weight_type"] != "QInt8" or int8["config"]["per_channel"] is not True:
        errors.append("INT8 configuration")
    if int8["config"]["alternatives_tried"] != 0 or int8["config"]["calibration_dataset"] is not None:
        errors.append("INT8 alternatives/calibration")
    if "MatMulInteger" not in int8["graph"]["quantized_ops"]:
        errors.append("INT8 missing MatMulInteger")
    if not any(row["name"].endswith("word_embeddings.weight") and row["data_type"] == "FLOAT" for row in int8["embeddings"]):
        errors.append("INT8 embeddings not FP32")

    phase_a = json.loads((BASE_DIR / "phase-a-parity.json").read_text(encoding="utf-8"))
    phase_b = json.loads((BASE_DIR / "phase-b-parity.json").read_text(encoding="utf-8"))
    int8_diff = json.loads((BASE_DIR / "int8-differences.json").read_text(encoding="utf-8"))
    repeat = json.loads((BASE_DIR / "repeat-comparison.json").read_text(encoding="utf-8"))
    resources = json.loads((BASE_DIR / "resource-measurements.json").read_text(encoding="utf-8"))
    if phase_a["status"] != "PASS" or phase_a["accepted_pair_parity"] != "200/200" or phase_a["accepted_extraction_parity"] != "400/400":
        errors.append("Phase A parity")
    if phase_b["status"] != "PASS" or phase_b["accepted_pair_parity"] != "200/200" or phase_b["accepted_extraction_parity"] != "400/400":
        errors.append("Phase B parity")
    if int8_diff["predictions_compared"] != 400 or int8_diff["pair_differences"] < 1:
        errors.append("INT8 difference evidence")
    if repeat["status"] != "IDENTICAL":
        errors.append("repeat comparison")
    if set(resources["configurations"]) != set(CONFIGS):
        errors.append("resource configurations")

    report = {
        "schema_version": "aligner-compact-validation-v1",
        "task": "ALIGNER-COMPACT-01",
        "status": "PASS" if not errors else "FAIL",
        "input_bundle_sha256": INPUT_BUNDLE_SHA256,
        "cases": len(rows),
        "configurations": list(CONFIGS),
        "prediction_records": counts,
        "prediction_status_counts": dict(sorted(status_counts.items())),
        "model_artifacts": {
            "full_weights_sha256": MODEL_SHA256,
            "truncated_manifest_sha256": sha256_file(LOCAL / "model/truncated-manifest.json"),
            "onnx_fp32_sha256": sha256_file(ONNX_FP32_MODEL),
            "onnx_int8_sha256": sha256_file(ONNX_INT8_MODEL),
        },
        "phase_a": {
            "status": phase_a["status"],
            "pairs": phase_a["accepted_pair_parity"],
            "extractions": phase_a["accepted_extraction_parity"],
            "tensor_exact_cases": phase_a["tensor_comparison"]["exact_cases"],
        },
        "phase_b": {
            "status": phase_b["status"],
            "pairs": phase_b["accepted_pair_parity"],
            "extractions": phase_b["accepted_extraction_parity"],
            "tensor_exact_cases": phase_b["tensor_comparison"]["exact_cases"],
            "max_abs_diff": phase_b["tensor_comparison"]["max_abs_diff"],
        },
        "int8": {
            "candidate": int8["candidate"],
            "pair_differences": int8_diff["pair_differences"],
            "prediction_differences": int8_diff["prediction_differences"],
            "cases_with_any_difference": int8_diff["cases_with_any_difference"],
        },
        "repeat_comparison": repeat["status"],
        "resource_configurations": list(resources["configurations"]),
        "errors": errors,
    }
    (BASE_DIR / "validation-report.json").write_text(
        json.dumps(report, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({"status": report["status"], "records": sum(counts.values()), "errors": len(errors)}, sort_keys=True))
    for error in errors[:20]:
        print(f"ERROR: {error}")
    return 0 if not errors else 2


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except (CompactError, KeyError, FileNotFoundError) as exc:
        print(f"BLOCKED: {exc}")
        raise SystemExit(2)
