#!/usr/bin/env python3
"""Verify frozen model/tokenizer hashes before corrected evidence runs."""

from __future__ import annotations

import json

from compact_common import (
    BASE_DIR,
    INPUT_BUNDLE_SHA256,
    LOCAL,
    MODEL_DIR,
    MODEL_SHA256,
    MODEL_WEIGHTS_BYTES,
    ONNX_FP32_MODEL,
    ONNX_INT8_MODEL,
    TRUNCATED_BUNDLE,
    file_manifest,
    sha256_file,
)

OUT = LOCAL / "evidence-r1"
OUT.mkdir(parents=True, exist_ok=True)


def main() -> int:
    truncated_manifest = json.loads((LOCAL / "model/truncated-manifest.json").read_text(encoding="utf-8"))
    fp32_manifest = json.loads((LOCAL / "model/onnx-fp32-manifest.json").read_text(encoding="utf-8"))
    int8_manifest = json.loads((LOCAL / "model/onnx-int8-manifest.json").read_text(encoding="utf-8"))
    checks = {
        "full_weights": {
            "path": str(MODEL_DIR / "model.safetensors"),
            "expected": MODEL_SHA256,
            "actual": sha256_file(MODEL_DIR / "model.safetensors"),
            "bytes": (MODEL_DIR / "model.safetensors").stat().st_size,
            "expected_bytes": MODEL_WEIGHTS_BYTES,
        },
        "truncated_weights": {
            "path": str(TRUNCATED_BUNDLE / "model.safetensors"),
            "expected": [row["sha256"] for row in truncated_manifest["derived_model"]["files"] if row["path"].endswith("model.safetensors")][0],
            "actual": sha256_file(TRUNCATED_BUNDLE / "model.safetensors"),
            "bytes": (TRUNCATED_BUNDLE / "model.safetensors").stat().st_size,
        },
        "onnx_fp32": {
            "path": str(ONNX_FP32_MODEL),
            "expected": fp32_manifest["model"]["sha256"],
            "actual": sha256_file(ONNX_FP32_MODEL),
            "bytes": ONNX_FP32_MODEL.stat().st_size,
        },
        "onnx_int8": {
            "path": str(ONNX_INT8_MODEL),
            "expected": int8_manifest["model"]["sha256"],
            "actual": sha256_file(ONNX_INT8_MODEL),
            "bytes": ONNX_INT8_MODEL.stat().st_size,
        },
        "input_bundle": {
            "path": str(BASE_DIR / "local-artifacts/input-100.jsonl"),
            "expected": INPUT_BUNDLE_SHA256,
            "actual": sha256_file(BASE_DIR / "local-artifacts/input-100.jsonl"),
        },
    }
    tokenizer_files = {}
    for name in ("tokenizer.json", "tokenizer_config.json", "vocab.txt"):
        reference = MODEL_DIR / name
        compact = TRUNCATED_BUNDLE / name
        tokenizer_files[name] = {
            "reference_sha256": sha256_file(reference),
            "compact_sha256": sha256_file(compact),
            "equal": sha256_file(reference) == sha256_file(compact),
        }
    config_manifest = [row for row in truncated_manifest["derived_model"]["files"] if row["path"].endswith("config.json")][0]
    config_check = {
        "reference_sha256": sha256_file(MODEL_DIR / "config.json"),
        "compact_sha256": sha256_file(TRUNCATED_BUNDLE / "config.json"),
        "compact_manifest_sha256": config_manifest["sha256"],
        "equal_to_compact_manifest": sha256_file(TRUNCATED_BUNDLE / "config.json") == config_manifest["sha256"],
        "note": "config intentionally differs: 8 retained layers vs 12 source layers",
    }
    errors = []
    for name, check in checks.items():
        if check["actual"] != check["expected"]:
            errors.append(name)
    for name, check in tokenizer_files.items():
        if not check["equal"]:
            errors.append(f"tokenizer/{name}")
    if not config_check["equal_to_compact_manifest"]:
        errors.append("compact/config.json")
    report = {
        "schema_version": "aligner-compact-evidence-models-v1",
        "task": "ALIGNER-COMPACT-01-EVIDENCE-R1",
        "status": "PASS" if not errors else "FAIL",
        "checks": checks,
        "tokenizer_files": tokenizer_files,
        "config": config_check,
        "truncated_manifest_sha256": sha256_file(LOCAL / "model/truncated-manifest.json"),
        "onnx_fp32_manifest_sha256": sha256_file(LOCAL / "model/onnx-fp32-manifest.json"),
        "onnx_int8_manifest_sha256": sha256_file(LOCAL / "model/onnx-int8-manifest.json"),
        "errors": errors,
        "notes": [
            "No model was regenerated, exported or quantized.",
            "These are the same artifacts used by the original ALIGNER-COMPACT-01 runs.",
        ],
    }
    (OUT / "models-identity.json").write_text(
        json.dumps(report, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({"status": report["status"], "errors": errors}, sort_keys=True))
    return 0 if not errors else 2


if __name__ == "__main__":
    raise SystemExit(main())
