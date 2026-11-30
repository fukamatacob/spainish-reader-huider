#!/usr/bin/env python3
"""Publish sanitized, sentence-free model/input identity manifests."""

from __future__ import annotations

import json
from pathlib import Path

from compact_common import (
    B_ARCHIVE_SHA256,
    BASE_DIR,
    INPUT_BUNDLE_SHA256,
    LOCAL,
    MODEL_EVIDENCE_SHA256,
    MODEL_REVISION,
    MODEL_SHA256,
    MODEL_WEIGHTS_BYTES,
    MWE02_R2_ARCHIVE_SHA256,
    MT_ONLY_SHA256,
    POLICY_MANIFEST_SHA256,
    PROJECTION_SHA256,
    REQUIREMENTS_LOCK_SHA256,
    SIMALIGN_ADAPTER_SHA256,
    SIMALIGN_COMMIT,
    SIMALIGN_CORE_SHA256,
    SIMALIGN_REFERENCE_COMMIT,
    SIMALIGN_TREE,
    U_LONGEST_SHA256,
    file_manifest,
    sha256_file,
)

OUT = BASE_DIR / "manifests"


def sanitized(value):
    if isinstance(value, str):
        if value.startswith(str(BASE_DIR)):
            return value.replace(str(BASE_DIR), ".")
        return value
    if isinstance(value, list):
        return [sanitized(item) for item in value]
    if isinstance(value, dict):
        return {key: sanitized(item) for key, item in value.items()}
    return value


def write(name: str, value: dict) -> None:
    path = OUT / name
    path.write_text(json.dumps(sanitized(value), ensure_ascii=False, sort_keys=True, indent=2) + "\n", encoding="utf-8")


def main() -> int:
    OUT.mkdir(parents=True, exist_ok=True)
    truncated = json.loads((LOCAL / "model/truncated-manifest.json").read_text(encoding="utf-8"))
    derived = truncated["derived_model"]
    write(
        "truncated-model.json",
        {
            "schema_version": "aligner-compact-truncated-model-public-v1",
            "task": "ALIGNER-COMPACT-01",
            "source": {
                "repo_id": truncated["source_model"]["repo_id"],
                "revision": MODEL_REVISION,
                "weights_sha256": MODEL_SHA256,
                "weights_bytes": MODEL_WEIGHTS_BYTES,
                "hidden_layers": truncated["source_model"]["hidden_layers"],
                "hidden_size": truncated["source_model"]["hidden_size"],
                "vocab_size": truncated["source_model"]["vocab_size"],
            },
            "derived": {
                "retained_encoder_layers": derived["retained_encoder_layers"],
                "retained_layer_indices": derived["retained_layer_indices"],
                "hidden_states_index": derived["hidden_states_index"],
                "removed_encoder_layers": derived["removed_encoder_layers"],
                "pooler": derived["pooler"],
                "retained_parameter_count": derived["retained_parameter_count"],
                "retained_parameter_bytes": derived["retained_parameter_bytes"],
                "removed_parameter_count": derived["removed_parameter_count"],
                "tensors_compared": len(derived["tensors"]),
                "tensor_identity": derived["tensor_identity"],
                "bundle_bytes": derived["bundle_bytes"],
                "weights_file_bytes": derived["weights_file_bytes"],
                "weights_sha256": [item["sha256"] for item in derived["files"] if item["path"].endswith("model.safetensors")][0],
            },
            "layer_mapping": truncated["layer_mapping"],
        },
    )
    onnx_fp32 = json.loads((LOCAL / "model/onnx-fp32-manifest.json").read_text(encoding="utf-8"))
    write(
        "onnx-fp32.json",
        {
            "schema_version": "aligner-compact-onnx-fp32-public-v1",
            "task": "ALIGNER-COMPACT-01",
            "status": onnx_fp32["status"],
            "model": {
                "bytes": onnx_fp32["model"]["bytes"],
                "sha256": onnx_fp32["model"]["sha256"],
            },
            "opset": onnx_fp32["opset"],
            "checker": onnx_fp32["checker"],
            "graph": {
                "nodes": onnx_fp32["graph"]["nodes"],
                "op_counts": onnx_fp32["graph"]["op_counts"],
                "inputs": onnx_fp32["graph"]["inputs"],
                "outputs": onnx_fp32["graph"]["outputs"],
            },
            "sample_check": onnx_fp32["sample_check"],
            "runtime": onnx_fp32["runtime"],
        },
    )
    int8 = json.loads((LOCAL / "model/onnx-int8-manifest.json").read_text(encoding="utf-8"))
    write(
        "onnx-int8.json",
        {
            "schema_version": "aligner-compact-onnx-int8-public-v1",
            "task": "ALIGNER-COMPACT-01",
            "status": int8["status"],
            "candidate": int8["candidate"],
            "config": int8["config"],
            "model": {"bytes": int8["model"]["bytes"], "sha256": int8["model"]["sha256"]},
            "source": {"bytes": int8["source"]["bytes"], "sha256": int8["source"]["sha256"]},
            "checker": int8["checker"],
            "graph": {
                "nodes": int8["graph"]["nodes"],
                "op_counts": int8["graph"]["op_counts"],
                "quantized_ops": int8["graph"]["quantized_ops"],
                "fp32_initializers": int8["graph"]["fp32_initializers"],
                "int8_initializers": int8["graph"]["int8_initializers"],
                "fp32_initializer_bytes": int8["graph"]["fp32_initializer_bytes"],
                "int8_initializer_bytes": int8["graph"]["int8_initializer_bytes"],
            },
            "embeddings": int8["embeddings"],
            "notes": int8["notes"],
        },
    )
    write(
        "input-identity.json",
        {
            "schema_version": "aligner-compact-input-public-v1",
            "task": "ALIGNER-COMPACT-01",
            "records": 100,
            "unique_case_ids": 100,
            "policies": ["tap", "u_longest"],
            "input_bundle_sha256": INPUT_BUNDLE_SHA256,
            "source_policy_manifest_sha256": POLICY_MANIFEST_SHA256,
            "input_projection_sha256": PROJECTION_SHA256,
            "u_longest_predictions_sha256": U_LONGEST_SHA256,
            "mt_only_sha256": MT_ONLY_SHA256,
            "generalization_01_b_archive_sha256": B_ARCHIVE_SHA256,
            "mwe02_r2_archive": {
                "expected_sha256": MWE02_R2_ARCHIVE_SHA256,
                "found_in_this_checkout": False,
                "note": (
                    "The archive itself was not present. Input identity was established from "
                    "the explicitly specified policy manifest, U-LONGEST, MT-only and projection hashes."
                ),
            },
            "reference": {
                "simalign_reference_commit": SIMALIGN_REFERENCE_COMMIT,
                "simalign_upstream_commit": SIMALIGN_COMMIT,
                "simalign_upstream_tree": SIMALIGN_TREE,
                "mbert_revision": MODEL_REVISION,
                "model_weights_sha256": MODEL_SHA256,
                "simalign_core_sha256": SIMALIGN_CORE_SHA256,
                "simalign_adapter_sha256": SIMALIGN_ADAPTER_SHA256,
                "model_evidence_sha256": MODEL_EVIDENCE_SHA256,
                "requirements_lock_sha256": REQUIREMENTS_LOCK_SHA256,
            },
        },
    )
    print(json.dumps({"status": "PUBLISHED", "files": sorted(path.name for path in OUT.glob("*.json"))}, sort_keys=True))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
