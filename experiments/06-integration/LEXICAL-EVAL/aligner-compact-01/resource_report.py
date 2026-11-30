#!/usr/bin/env python3
"""Aggregate deployable bytes, dependency footprint and serial resource measurements."""

from __future__ import annotations

import json
import platform
import shutil
import statistics
import subprocess
from pathlib import Path

from compact_common import BASE_DIR, LOCAL, read_jsonl, sha256_file

def display_path(value):
    text = str(value)
    root = str(BASE_DIR.parents[4].parent)
    if text.startswith(root + "/"):
        return text[len(root) + 1 :]
    return text


def sanitize(value):
    if isinstance(value, str):
        return display_path(value)
    if isinstance(value, list):
        return [sanitize(item) for item in value]
    if isinstance(value, dict):
        return {key: sanitize(item) for key, item in value.items()}
    return value


CONFIGS = {
    "full": [LOCAL / "runs/full", LOCAL / "runs/full-run2"],
    "truncated": [LOCAL / "runs/truncated", LOCAL / "runs/truncated-run2"],
    "onnx_fp32": [LOCAL / "runs/onnx_fp32", LOCAL / "runs/onnx_fp32-run2"],
    "onnx_int8": [LOCAL / "runs/onnx_int8", LOCAL / "runs/onnx_int8-run2"],
}
VENV = BASE_DIR / ".venv-onnx"
REFERENCE_VENV = (
    BASE_DIR.parents[4]
    / "simalign-desktop-01"
    / "experiments/06-integration/LEXICAL-EVAL/simalign-desktop-01/.venv"
)


def venv_kb(path: Path) -> int | None:
    if not path.exists():
        return None
    total = 0
    for item in path.rglob("*"):
        if item.is_file():
            total += item.stat().st_size
    return total // 1024


def package_sizes(site_packages: Path) -> dict[str, int]:
    result = {}
    if not site_packages.exists():
        return result
    for name in ("torch", "transformers", "onnx", "onnxruntime", "tokenizers", "numpy", "scipy", "sklearn"):
        path = site_packages / name
        if path.exists():
            total = sum(item.stat().st_size for item in path.rglob("*") if item.is_file())
            result[name] = total
    return result


def main() -> int:
    report = {
        "schema_version": "aligner-compact-resources-v1",
        "task": "ALIGNER-COMPACT-01",
        "host": {
            "platform": platform.platform(),
            "machine": platform.machine(),
            "cpu": subprocess.run(["sysctl", "-n", "machdep.cpu.brand_string"], capture_output=True, text=True).stdout.strip(),
            "logical_cpus": 8,
            "note": "macOS arm64 desktop measurements; not Android latency",
        },
        "settings": {
            "torch_threads": 8,
            "torch_interop_threads": 1,
            "onnx_intra_op_threads": 8,
            "onnx_inter_op_threads": 1,
            "serial_execution": True,
            "concurrent_inference": False,
        },
        "configurations": {},
        "dependency_footprint": {
            "actual_runner_venv": str(VENV),
            "actual_runner_venv_kib": venv_kb(VENV),
            "actual_runner_packages_bytes": package_sizes(VENV / "lib/python3.11/site-packages"),
            "reference_venv": str(REFERENCE_VENV),
            "reference_venv_kib": venv_kb(REFERENCE_VENV),
            "note": "dependency footprint is separate from model bundle bytes",
        },
    }
    bundle_sizes = {}
    for configuration, dirs in CONFIGS.items():
        runs = []
        for directory in dirs:
            manifest = json.loads((directory / "run-manifest.json").read_text(encoding="utf-8"))
            runs.append(
                {
                    "run": manifest["run_label"],
                    "manifest_sha256": sha256_file(directory / "run-manifest.json"),
                    "bundle_bytes": manifest["model"]["bundle"]["total_bytes"],
                    "model_file_bytes": manifest["model"]["files"][0]["bytes"],
                    "cold_init_ms": manifest["timing"]["process_start_to_model_loaded_ms"],
                    "model_load_ms": manifest["timing"]["model_load_ms"],
                    "warmup_ms": manifest["timing"]["warmup_ms"],
                    "run_wall_ms": manifest["timing"]["run_wall_ms"],
                    "case_total_ms": manifest["timing"]["case_total_ms"],
                    "preprocessing_ms": manifest["timing"]["preprocessing_ms"],
                    "alignment_joint_ms": manifest["timing"]["alignment_joint_ms"],
                    "extraction_ms": manifest["timing"]["extraction_ms"],
                    "peak_rss_kb": manifest["memory"]["peak_rss_kb"],
                    "status_counts": manifest["status_counts"],
                }
            )
        bundle_sizes[configuration] = runs[0]["bundle_bytes"]
        report["configurations"][configuration] = {
            "runs": runs,
            "bundle_bytes": runs[0]["bundle_bytes"],
            "model_file_bytes": runs[0]["model_file_bytes"],
            "mean_p50_alignment_ms": statistics.fmean(run["alignment_joint_ms"]["p50"] for run in runs),
            "mean_p50_case_total_ms": statistics.fmean(run["case_total_ms"]["p50"] for run in runs),
            "mean_peak_rss_kb": statistics.fmean(run["peak_rss_kb"] for run in runs),
        }
    full = bundle_sizes["full"]
    onnx_fp32 = bundle_sizes["onnx_fp32"]
    int8 = bundle_sizes["onnx_int8"]
    report["size_summary"] = {
        "full_bundle_bytes": full,
        "truncated_bundle_bytes": bundle_sizes["truncated"],
        "onnx_fp32_bundle_bytes": onnx_fp32,
        "onnx_int8_bundle_bytes": int8,
        "truncated_percent_of_full": round(100.0 * bundle_sizes["truncated"] / full, 3),
        "onnx_fp32_percent_of_full": round(100.0 * onnx_fp32 / full, 3),
        "onnx_int8_percent_of_full": round(100.0 * int8 / full, 3),
        "int8_percent_of_onnx_fp32": round(100.0 * int8 / onnx_fp32, 3),
        "int8_reduction_vs_onnx_fp32_percent": round(100.0 * (onnx_fp32 - int8) / onnx_fp32, 3),
        "fourfold_compression_claimed": False,
    }
    (BASE_DIR / "resource-measurements.json").write_text(
        json.dumps(sanitize(report), ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({"status": "MEASURED", "size_summary": report["size_summary"], "configs": list(report["configurations"])}, sort_keys=True))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
