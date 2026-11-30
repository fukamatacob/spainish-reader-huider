#!/usr/bin/env python3
"""Validate corrected evidence runs and all R1 reports."""

from __future__ import annotations

import json
from pathlib import Path

import numpy as np

from compact_common import BASE_DIR, INPUT_BUNDLE_SHA256, LOCAL, read_jsonl, sha256_file
from simalign_core import parse_source_span, utf16_slice

EVIDENCE = LOCAL / "evidence-r1"
CORRECTED = LOCAL / "corrected/runs"
CONFIGS = ("full", "truncated", "onnx_fp32", "onnx_int8")


def main() -> int:
    if sha256_file(BASE_DIR / "local-artifacts/input-100.jsonl") != INPUT_BUNDLE_SHA256:
        raise RuntimeError("input bundle hash")
    rows = read_jsonl(BASE_DIR / "local-artifacts/input-100.jsonl")
    by_id = {row["case_id"]: row for row in rows}
    if len(rows) != 100 or len(by_id) != 100:
        raise RuntimeError("input case count")
    errors = []
    counts = {}
    status_counts = {}
    for configuration in CONFIGS:
        for run_name in ("run", "run2"):
            directory = CORRECTED / (configuration if run_name == "run" else f"{configuration}-run2")
            manifest = json.loads((directory / "run-manifest.json").read_text(encoding="utf-8"))
            if manifest["configuration"] != configuration or manifest["status"] != "COMPLETE":
                errors.append(f"{configuration}/{run_name}: manifest")
            if manifest["cases"] != 100 or manifest["predictions"] != 400:
                errors.append(f"{configuration}/{run_name}: counts")
            inputs = {row["case_id"]: row for row in read_jsonl(directory / "model-inputs.jsonl")}
            if set(inputs) != set(by_id):
                errors.append(f"{configuration}/{run_name}: input cases")
            for case_id, row in inputs.items():
                if row["truncated"] or row["sequence_length"] > 512:
                    errors.append(f"{configuration}/{run_name}/{case_id}: truncation")
            raw = {row["case_id"]: row for row in read_jsonl(directory / "raw-alignments.jsonl")}
            if set(raw) != set(by_id):
                errors.append(f"{configuration}/{run_name}: raw cases")
            for method in ("argmax", "itermax"):
                for policy in ("tap", "u_longest"):
                    records = read_jsonl(directory / f"predictions-{method}-{policy}.jsonl")
                    if len(records) != 100:
                        errors.append(f"{configuration}/{run_name}/{method}/{policy}: count")
                    for record in records:
                        case = by_id[record["case_id"]]
                        expected_span = case["tap"] if policy == "tap" else case["u_longest_span"]
                        if record["selected_source_span"] != expected_span:
                            errors.append(f"{configuration}/{run_name}/{method}/{policy}: source span")
                        try:
                            parse_source_span(case["sentence"], record["selected_source_span"], "selected")
                        except Exception as exc:
                            errors.append(f"{configuration}/{run_name}/{method}/{policy}: {exc}")
                        if record["status"] == "OK":
                            span = record["target_en_span"]
                            if span is None or record["primary_translation"] != span["surface"]:
                                errors.append(f"{configuration}/{run_name}/{method}/{policy}: OK")
                            elif utf16_slice(case["mt_text"], span["start"], span["end"]) != span["surface"]:
                                errors.append(f"{configuration}/{run_name}/{method}/{policy}: target slice")
                        elif record["status"] == "ABSTAIN":
                            if record["target_en_span"] is not None or record["primary_translation"] is not None:
                                errors.append(f"{configuration}/{run_name}/{method}/{policy}: ABSTAIN values")
                            if not record["abstention_reason"]:
                                errors.append(f"{configuration}/{run_name}/{method}/{policy}: ABSTAIN reason")
                        else:
                            errors.append(f"{configuration}/{run_name}/{method}/{policy}: status")
                        status_counts[f"{configuration}-{run_name}-{method}-{policy}-{record['status']}"] = (
                            status_counts.get(f"{configuration}-{run_name}-{method}-{policy}-{record['status']}", 0) + 1
                        )
                        counts[configuration] = counts.get(configuration, 0) + 1

            vectors = sorted((directory / "vectors").glob("*.npz"))
            if len(vectors) != 100:
                errors.append(f"{configuration}/{run_name}: vector count")
            for path in vectors:
                z = np.load(path)
                if set(z.files) != {
                    "source",
                    "target",
                    "source_attention_mask",
                    "target_attention_mask",
                    "source_count",
                    "target_count",
                }:
                    errors.append(f"{configuration}/{run_name}/{path.name}: vector keys")
                    continue
                case_id = path.stem
                if case_id not in inputs:
                    errors.append(f"{configuration}/{run_name}/{path.name}: unknown case")
                    continue
                source_count = int(z["source_count"])
                target_count = int(z["target_count"])
                if source_count != inputs[case_id]["source_subtoken_count"]:
                    errors.append(f"{configuration}/{run_name}/{path.name}: source count")
                if target_count != inputs[case_id]["target_subtoken_count"]:
                    errors.append(f"{configuration}/{run_name}/{path.name}: target count")
                if z["source"].shape != (source_count, 768) or z["target"].shape != (target_count, 768):
                    errors.append(f"{configuration}/{run_name}/{path.name}: shape")
                if int(z["source_attention_mask"].sum()) != source_count + 2:
                    errors.append(f"{configuration}/{run_name}/{path.name}: source mask")
                if int(z["target_attention_mask"].sum()) != target_count + 2:
                    errors.append(f"{configuration}/{run_name}/{path.name}: target mask")
                if np.array_equal(z["source"][: min(source_count, target_count)], z["target"][: min(source_count, target_count)]):
                    errors.append(f"{configuration}/{run_name}/{path.name}: shared prefix")

    repeat = json.loads((EVIDENCE / "repeat-comparison-corrected.json").read_text(encoding="utf-8"))
    if repeat["status"] != "IDENTICAL" or repeat["differences"]:
        errors.append("corrected repeat comparison")
    for configuration, entry in repeat["configurations"].items():
        if not entry["vector_file_set_equal"] or entry["vector_file_count_run1"] != 100 or entry["vector_file_count_run2"] != 100:
            errors.append(f"{configuration}: corrected vector set")
    phase_a = json.loads((EVIDENCE / "phase-a-parity-corrected.json").read_text(encoding="utf-8"))
    phase_b = json.loads((EVIDENCE / "phase-b-parity-corrected.json").read_text(encoding="utf-8"))
    if phase_a["status"] != "PASS" or phase_a["accepted_pair_parity"] != "200/200" or phase_a["accepted_extraction_parity"] != "400/400":
        errors.append("corrected Phase A")
    if phase_b["status"] != "PASS" or phase_b["accepted_pair_parity"] != "200/200" or phase_b["accepted_extraction_parity"] != "400/400":
        errors.append("corrected Phase B")
    comparison = json.loads((EVIDENCE / "comparison-original-vs-corrected.json").read_text(encoding="utf-8"))
    if comparison["status"] != "PASS":
        errors.append("original vs corrected")
    for configuration, entry in comparison["corrected_vector_validation"].items():
        if entry["files"] != 200 or entry["files_with_shared_source_target_prefix"] != 0 or entry["invalid_files"]:
            errors.append(f"{configuration}: corrected vectors")
    models = json.loads((EVIDENCE / "models-identity.json").read_text(encoding="utf-8"))
    if models["status"] != "PASS":
        errors.append("models identity")

    report = {
        "schema_version": "aligner-compact-evidence-r1-validation-v1",
        "task": "ALIGNER-COMPACT-01-EVIDENCE-R1",
        "status": "PASS" if not errors else "FAIL",
        "input_bundle_sha256": INPUT_BUNDLE_SHA256,
        "configurations": list(CONFIGS),
        "runs": 8,
        "cases_per_run": 100,
        "prediction_records": sum(counts.values()),
        "prediction_records_by_configuration": counts,
        "status_counts": dict(sorted(status_counts.items())),
        "corrected_vector_files": 800,
        "corrected_vector_prefix_defects": 0,
        "repeat_comparison": repeat["status"],
        "phase_a": phase_a["status"],
        "phase_b": phase_b["status"],
        "models_identity": models["status"],
        "errors": errors,
    }
    (EVIDENCE / "validation.json").write_text(
        json.dumps(report, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({"status": report["status"], "records": report["prediction_records"], "errors": len(errors)}, sort_keys=True))
    for error in errors[:20]:
        print(f"ERROR: {error}")
    return 0 if not errors else 2


if __name__ == "__main__":
    raise SystemExit(main())
