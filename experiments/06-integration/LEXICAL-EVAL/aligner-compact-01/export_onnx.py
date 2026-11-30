#!/usr/bin/env python3
"""Export the exact 8-layer embedding model to ONNX FP32 (opset 17)."""

from __future__ import annotations

import json
import time

import numpy as np
import onnx
import onnxruntime as ort
import torch
from torch import nn
from transformers import BertModel

from compact_common import (
    BASE_DIR,
    LOCAL,
    ONNX_FP32_MODEL,
    TRUNCATED_BUNDLE,
    check_reference_identity,
    file_manifest,
    read_jsonl,
    sha256_file,
)
from compact_aligner import load_tokenizer

OPSET = 17


class EmbeddingOutput(nn.Module):
    def __init__(self, model: BertModel):
        super().__init__()
        self.model = model

    def forward(self, input_ids, attention_mask, token_type_ids):
        return self.model(
            input_ids=input_ids,
            attention_mask=attention_mask,
            token_type_ids=token_type_ids,
            output_hidden_states=False,
            return_dict=False,
        )[0]


def main() -> int:
    check_reference_identity()
    if ONNX_FP32_MODEL.exists():
        ONNX_FP32_MODEL.unlink()
    model = BertModel.from_pretrained(str(TRUNCATED_BUNDLE), add_pooling_layer=False).eval()
    if model.config.num_hidden_layers != 8:
        raise RuntimeError("truncated model must have 8 layers")
    wrapper = EmbeddingOutput(model).eval()
    tokenizer = load_tokenizer(TRUNCATED_BUNDLE)
    rows = read_jsonl(BASE_DIR / "local-artifacts/input-100.jsonl")
    sample = rows[0]
    encoded = tokenizer([sample["sentence"], sample["mt_text"]], padding=True, truncation=False, return_tensors="pt")
    inputs = (
        encoded["input_ids"],
        encoded["attention_mask"],
        encoded["token_type_ids"],
    )
    started = time.perf_counter()
    torch.onnx.export(
        wrapper,
        inputs,
        str(ONNX_FP32_MODEL),
        input_names=["input_ids", "attention_mask", "token_type_ids"],
        output_names=["hidden_state_8"],
        dynamic_axes={
            "input_ids": {0: "batch", 1: "sequence"},
            "attention_mask": {0: "batch", 1: "sequence"},
            "token_type_ids": {0: "batch", 1: "sequence"},
            "hidden_state_8": {0: "batch", 1: "sequence"},
        },
        opset_version=OPSET,
        do_constant_folding=True,
        export_params=True,
    )
    export_ms = (time.perf_counter() - started) * 1000.0
    onnx_model = onnx.load(str(ONNX_FP32_MODEL))
    onnx.checker.check_model(onnx_model)
    graph = onnx_model.graph
    inputs_info = [
        {
            "name": item.name,
            "elem_type": item.type.tensor_type.elem_type,
            "shape": [dim.dim_param or dim.dim_value for dim in item.type.tensor_type.shape.dim],
        }
        for item in graph.input
    ]
    outputs_info = [
        {
            "name": item.name,
            "elem_type": item.type.tensor_type.elem_type,
            "shape": [dim.dim_param or dim.dim_value for dim in item.type.tensor_type.shape.dim],
        }
        for item in graph.output
    ]
    from collections import Counter

    op_counts = Counter(node.op_type for node in graph.node)
    initializer_count = len(graph.initializer)
    initializer_bytes = sum(len(item.raw_data) for item in graph.initializer)

    session = ort.InferenceSession(
        str(ONNX_FP32_MODEL),
        providers=["CPUExecutionProvider"],
        sess_options=ort.SessionOptions(),
    )
    ort_inputs = {name: inputs[index].numpy() for index, name in enumerate(["input_ids", "attention_mask", "token_type_ids"])}
    onnx_output = session.run(["hidden_state_8"], ort_inputs)[0]
    with torch.no_grad():
        torch_output = wrapper(*inputs).numpy()
    diff = np.abs(onnx_output.astype(np.float64) - torch_output.astype(np.float64))
    manifest = {
        "schema_version": "aligner-compact-onnx-export-v1",
        "task": "ALIGNER-COMPACT-01",
        "phase": "B",
        "status": "EXPORTED",
        "model": file_manifest(ONNX_FP32_MODEL),
        "opset": OPSET,
        "export_ms": round(export_ms, 3),
        "checker": "PASS",
        "graph": {
            "nodes": len(graph.node),
            "op_counts": dict(sorted(op_counts.items())),
            "initializers": initializer_count,
            "initializer_raw_bytes": initializer_bytes,
            "inputs": inputs_info,
            "outputs": outputs_info,
        },
        "sample_check": {
            "case_id": sample["case_id"],
            "input_shape": list(inputs[0].shape),
            "output_shape": list(onnx_output.shape),
            "max_abs_diff": float(diff.max()),
            "mean_abs_diff": float(diff.mean()),
            "exact_equal": bool(np.array_equal(onnx_output, torch_output)),
        },
        "runtime": {
            "onnx": onnx.__version__,
            "onnxruntime": ort.__version__,
            "torch": torch.__version__,
        },
        "notes": [
            "The exported graph is the truncated 8-layer model and returns only the embedding output.",
            "No pooler, no hidden-state tuple and no unused encoder layers are exported.",
        ],
    }
    (LOCAL / "model/onnx-fp32-manifest.json").write_text(
        json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({
        "status": "EXPORTED",
        "bytes": ONNX_FP32_MODEL.stat().st_size,
        "sha256": sha256_file(ONNX_FP32_MODEL),
        "nodes": len(graph.node),
        "sample_max_abs_diff": manifest["sample_check"]["max_abs_diff"],
        "sample_exact_equal": manifest["sample_check"]["exact_equal"],
    }, sort_keys=True))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
