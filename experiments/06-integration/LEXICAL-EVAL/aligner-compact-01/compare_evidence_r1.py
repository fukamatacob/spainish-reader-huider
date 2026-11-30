#!/usr/bin/env python3
"""Compare corrected evidence runs with the original ALIGNER-COMPACT-01 runs."""

from __future__ import annotations

import json
from pathlib import Path

import numpy as np

from compact_common import BASE_DIR, LOCAL, canonical_json, read_jsonl, sha256_bytes

ORIGINAL_ROOT = LOCAL / "runs"
CORRECTED_ROOT = LOCAL / "corrected/runs"
OUT = LOCAL / "evidence-r1"
CONFIGS = ("full", "truncated", "onnx_fp32", "onnx_int8")


def semantic(value):
    if isinstance(value, dict):
        return {
            key: semantic(item)
            for key, item in value.items()
            if key not in {"timing", "memory", "latency_ms", "run_label"}
        }
    if isinstance(value, list):
        return [semantic(item) for item in value]
    return value


def compare_jsonl(first: Path, second: Path) -> bool:
    return semantic(read_jsonl(first)) == semantic(read_jsonl(second))


def vector_common_prefix(source: np.ndarray, target: np.ndarray) -> bool:
    count = min(len(source), len(target))
    if count == 0:
        return False
    return bool(np.array_equal(source[:count], target[:count]))


def main() -> int:
    OUT.mkdir(parents=True, exist_ok=True)
    report = {
        "schema_version": "aligner-compact-evidence-r1-comparison-v1",
        "task": "ALIGNER-COMPACT-01-EVIDENCE-R1",
        "original_root": str(ORIGINAL_ROOT),
        "corrected_root": str(CORRECTED_ROOT),
        "comparisons": {},
        "differences": [],
        "original_vector_defect": {},
        "corrected_vector_validation": {},
    }
    for configuration in CONFIGS:
        entry = {"runs": {}}
        for run_name, original_name, corrected_name in (
            ("run1", configuration, configuration),
            ("run2", f"{configuration}-run2", f"{configuration}-run2"),
        ):
            original = ORIGINAL_ROOT / original_name
            corrected = CORRECTED_ROOT / corrected_name
            run_entry = {"files": {}, "model_inputs_identical": True, "pairs_identical": True, "predictions_identical": True}
            input_a = read_jsonl(original / "model-inputs.jsonl")
            input_b = read_jsonl(corrected / "model-inputs.jsonl")
            run_entry["model_inputs_identical"] = input_a == input_b
            if not run_entry["model_inputs_identical"]:
                report["differences"].append(f"{configuration}/{run_name}/model-inputs")
            raw_a = read_jsonl(original / "raw-alignments.jsonl")
            raw_b = read_jsonl(corrected / "raw-alignments.jsonl")
            run_entry["pairs_identical"] = [
                (row["case_id"], row["methods"]) for row in raw_a
            ] == [(row["case_id"], row["methods"]) for row in raw_b]
            if not run_entry["pairs_identical"]:
                report["differences"].append(f"{configuration}/{run_name}/pairs")
            for method in ("argmax", "itermax"):
                for policy in ("tap", "u_longest"):
                    name = f"predictions-{method}-{policy}.jsonl"
                    equal = compare_jsonl(original / name, corrected / name)
                    run_entry["files"][name] = equal
                    if not equal:
                        run_entry["predictions_identical"] = False
                        report["differences"].append(f"{configuration}/{run_name}/{name}")
            entry["runs"][run_name] = run_entry

        # Original target-vector defect: source and target share the row-0 prefix.
        original_defect = 0
        original_files = 0
        for original_dir in (ORIGINAL_ROOT / configuration, ORIGINAL_ROOT / f"{configuration}-run2"):
            for path in sorted((original_dir / "vectors").glob("*.npz")):
                original_files += 1
                z = np.load(path)
                if vector_common_prefix(z["source"], z["target"]):
                    original_defect += 1
        corrected_prefix = 0
        corrected_checked = 0
        corrected_invalid = []
        for corrected_dir in (CORRECTED_ROOT / configuration, CORRECTED_ROOT / f"{configuration}-run2"):
            model_inputs = {
                row["case_id"]: row
                for row in read_jsonl(corrected_dir / "model-inputs.jsonl")
            }
            for path in sorted((corrected_dir / "vectors").glob("*.npz")):
                corrected_checked += 1
                z = np.load(path)
                case_id = path.stem
                expected = model_inputs[case_id]
                required = {"source", "target", "source_attention_mask", "target_attention_mask", "source_count", "target_count"}
                if set(z.files) != required:
                    corrected_invalid.append({"case_id": case_id, "reason": "keys", "keys": z.files})
                    continue
                source_count = int(z["source_count"])
                target_count = int(z["target_count"])
                if expected["source_subtoken_count"] != source_count or expected["target_subtoken_count"] != target_count:
                    corrected_invalid.append({"case_id": case_id, "reason": "counts"})
                if z["source"].shape != (source_count, 768) or z["target"].shape != (target_count, 768):
                    corrected_invalid.append({"case_id": case_id, "reason": "shapes"})
                if len(z["source_attention_mask"]) != expected["sequence_length"]:
                    corrected_invalid.append({"case_id": case_id, "reason": "source-mask-length"})
                if len(z["target_attention_mask"]) != expected["sequence_length"]:
                    corrected_invalid.append({"case_id": case_id, "reason": "target-mask-length"})
                if int(z["source_attention_mask"].sum()) != source_count + 2:
                    corrected_invalid.append({"case_id": case_id, "reason": "source-mask-sum"})
                if int(z["target_attention_mask"].sum()) != target_count + 2:
                    corrected_invalid.append({"case_id": case_id, "reason": "target-mask-sum"})
                if vector_common_prefix(z["source"], z["target"]):
                    corrected_prefix += 1
        if corrected_prefix != 0:
            report["differences"].append(f"{configuration}/corrected-common-prefix")
        if corrected_invalid:
            report["differences"].append(f"{configuration}/corrected-vector-validation")
        report["original_vector_defect"][configuration] = {
            "files": original_files,
            "files_with_shared_source_target_prefix": original_defect,
        }
        report["corrected_vector_validation"][configuration] = {
            "files": corrected_checked,
            "files_with_shared_source_target_prefix": corrected_prefix,
            "invalid_files": corrected_invalid,
        }
        entry["all_equal"] = all(
            run["model_inputs_identical"] and run["pairs_identical"] and run["predictions_identical"]
            for run in entry["runs"].values()
        )
        report["comparisons"][configuration] = entry

    if len(report["differences"]) > 0:
        report["status"] = "BLOCKED"
    else:
        report["status"] = "PASS"
    (OUT / "comparison-original-vs-corrected.json").write_text(
        json.dumps(report, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({
        "status": report["status"],
        "differences": report["differences"],
        "original_defect": report["original_vector_defect"],
        "corrected_prefix": {key: value["files_with_shared_source_target_prefix"] for key, value in report["corrected_vector_validation"].items()},
    }, sort_keys=True))
    return 0 if report["status"] == "PASS" else 2


if __name__ == "__main__":
    raise SystemExit(main())
