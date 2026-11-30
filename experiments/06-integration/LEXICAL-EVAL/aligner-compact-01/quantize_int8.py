#!/usr/bin/env python3
"""Create exactly one dynamic INT8 candidate from the FP32 ONNX model."""

from __future__ import annotations

import json
from collections import Counter

import onnx
from onnx import TensorProto
from onnxruntime.quantization import QuantType, quantize_dynamic

from compact_common import (
    LOCAL,
    ONNX_FP32_MODEL,
    ONNX_INT8_MODEL,
    file_manifest,
    sha256_file,
)


DTYPE_NAMES = {value: name for name, value in TensorProto.DataType.items()}


def initializer_summary(model: onnx.ModelProto) -> dict:
    rows = []
    total_bytes = 0
    for item in model.graph.initializer:
        raw = item.raw_data
        size = len(raw)
        total_bytes += size
        rows.append(
            {
                "name": item.name,
                "dims": list(item.dims),
                "data_type": DTYPE_NAMES.get(item.data_type, str(item.data_type)),
                "bytes": size,
            }
        )
    by_type: dict[str, dict[str, int]] = {}
    for row in rows:
        bucket = by_type.setdefault(row["data_type"], {"count": 0, "bytes": 0})
        bucket["count"] += 1
        bucket["bytes"] += row["bytes"]
    return {
        "count": len(rows),
        "total_bytes": total_bytes,
        "by_data_type": by_type,
        "initializers": rows,
    }


def main() -> int:
    if not ONNX_FP32_MODEL.exists():
        raise RuntimeError("FP32 ONNX model is missing")
    if ONNX_INT8_MODEL.exists():
        ONNX_INT8_MODEL.unlink()
    quantize_dynamic(
        model_input=str(ONNX_FP32_MODEL),
        model_output=str(ONNX_INT8_MODEL),
        op_types_to_quantize=["MatMul"],
        per_channel=True,
        reduce_range=False,
        weight_type=QuantType.QInt8,
    )
    model = onnx.load(str(ONNX_INT8_MODEL))
    onnx.checker.check_model(model)
    op_counts = Counter(node.op_type for node in model.graph.node)
    fp32 = initializer_summary(onnx.load(str(ONNX_FP32_MODEL)))
    int8 = initializer_summary(model)
    quantized_ops = {
        key: value
        for key, value in op_counts.items()
        if key in {"MatMulInteger", "DynamicQuantizeLinear", "DequantizeLinear", "QLinearMatMul"}
    }
    manifest = {
        "schema_version": "aligner-compact-int8-v1",
        "task": "ALIGNER-COMPACT-01",
        "phase": "C",
        "status": "QUANTIZED",
        "candidate": "dynamic-int8-per-channel-matmul",
        "config": {
            "quantizer": "onnxruntime.quantization.quantize_dynamic",
            "weight_type": "QInt8",
            "per_channel": True,
            "reduce_range": False,
            "op_types_to_quantize": ["MatMul"],
            "calibration_dataset": None,
            "layer_exclusions": [],
            "alternatives_tried": 0,
        },
        "source": file_manifest(ONNX_FP32_MODEL),
        "model": file_manifest(ONNX_INT8_MODEL),
        "checker": "PASS",
        "graph": {
            "nodes": len(model.graph.node),
            "op_counts": dict(sorted(op_counts.items())),
            "quantized_ops": quantized_ops,
            "fp32_initializers": {
                key: fp32[key] for key in ("count", "total_bytes", "by_data_type")
            },
            "int8_initializers": {
                key: int8[key] for key in ("count", "total_bytes", "by_data_type")
            },
            "fp32_initializer_bytes": fp32["total_bytes"],
            "int8_initializer_bytes": int8["total_bytes"],
        },
        "embeddings": [
            row
            for row in int8["initializers"]
            if "embedding" in row["name"].lower() or "word_embeddings" in row["name"].lower()
        ],
        "initializers": int8["initializers"],
        "notes": [
            "Exactly one candidate was created; no alternative quantization configuration was tried.",
            "No calibration dataset was used.",
            "Embedding Gather weights are not MatMul and remain in their source type.",
        ],
    }
    (LOCAL / "model/onnx-int8-manifest.json").write_text(
        json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({
        "status": "QUANTIZED",
        "bytes": ONNX_INT8_MODEL.stat().st_size,
        "sha256": sha256_file(ONNX_INT8_MODEL),
        "nodes": len(model.graph.node),
        "quantized_ops": quantized_ops,
        "fp32_initializer_bytes": fp32["total_bytes"],
        "int8_initializer_bytes": int8["total_bytes"],
    }, sort_keys=True))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
