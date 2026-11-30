#!/usr/bin/env python3
"""Run one ALIGNER-COMPACT-01 configuration over all 100 frozen cases."""

from __future__ import annotations

import time

PROCESS_START = time.perf_counter()

import argparse
import json
import platform
import resource
import statistics
import sys
from pathlib import Path
from typing import Any

import torch

from compact_aligner import (
    MAX_LENGTH,
    OnnxEmbeddingLoader,
    TorchEmbeddingLoader,
    load_onnx_session,
    load_tokenizer,
    load_torch_model,
    make_sentence_aligner,
    run_case,
)
from compact_common import (
    BASE_DIR,
    INPUT_BUNDLE,
    INPUT_BUNDLE_SHA256,
    LOCAL,
    MODEL_DIR,
    MODEL_SHA256,
    ONNX_FP32_MODEL,
    ONNX_INT8_MODEL,
    ONNX_FP32_RUN,
    ONNX_INT8_RUN,
    TRUNCATED_BUNDLE,
    TRUNCATED_RUN,
    FULL_RUN,
    CompactError,
    canonical_json,
    check_reference_identity,
    file_manifest,
    read_jsonl,
    sha256_bytes,
    sha256_file,
    write_jsonl,
)

CONFIGS = {
    "full": FULL_RUN,
    "truncated": TRUNCATED_RUN,
    "onnx_fp32": ONNX_FP32_RUN,
    "onnx_int8": ONNX_INT8_RUN,
}
TORCH_THREADS = 8
WARMUP_SOURCE = ["El", "gato", "duerme", "en", "la", "casa", "."]
WARMUP_TARGET = ["The", "cat", "sleeps", "in", "the", "house", "."]


def peak_rss_kb() -> int:
    value = int(resource.getrusage(resource.RUSAGE_SELF).ru_maxrss)
    return value if sys.platform != "darwin" else value // 1024


def percentile(values: list[float], p: float) -> float:
    if not values:
        return 0.0
    ordered = sorted(values)
    import math

    return ordered[max(0, math.ceil(p / 100.0 * len(ordered)) - 1)]


def latency_stats(values: list[float]) -> dict[str, float]:
    if not values:
        return {"count": 0}
    return {
        "count": len(values),
        "min": min(values),
        "p50": percentile(values, 50),
        "p95": percentile(values, 95),
        "max": max(values),
        "mean": statistics.fmean(values),
    }


def bundle_bytes(configuration: str) -> dict[str, Any]:
    if configuration == "full":
        files = [file_manifest(path) for path in sorted(MODEL_DIR.iterdir()) if path.is_file()]
    elif configuration == "truncated":
        files = [file_manifest(path) for path in sorted(TRUNCATED_BUNDLE.iterdir()) if path.is_file()]
    else:
        model = ONNX_FP32_MODEL if configuration == "onnx_fp32" else ONNX_INT8_MODEL
        files = [
            file_manifest(model),
            *[
                file_manifest(TRUNCATED_BUNDLE / name)
                for name in ("config.json", "tokenizer.json", "tokenizer_config.json", "vocab.txt")
            ],
        ]
    return {"files": files, "total_bytes": sum(item["bytes"] for item in files)}


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--config", choices=sorted(CONFIGS), required=True)
    parser.add_argument("--out-dir", type=Path, default=None)
    parser.add_argument("--run-label", default="run1")
    parser.add_argument("--skip-warmup", action="store_true")
    args = parser.parse_args()
    out_dir = args.out_dir or CONFIGS[args.config]
    out_dir.mkdir(parents=True, exist_ok=True)
    vectors_dir = out_dir / "vectors"
    if vectors_dir.exists():
        import shutil

        shutil.rmtree(vectors_dir)
    vectors_dir.mkdir(parents=True)

    torch.set_num_threads(TORCH_THREADS)
    try:
        torch.set_num_interop_threads(1)
    except RuntimeError:
        pass
    torch.manual_seed(0)

    if sha256_file(INPUT_BUNDLE) != INPUT_BUNDLE_SHA256:
        raise CompactError("input bundle hash changed")
    rows = read_jsonl(INPUT_BUNDLE)
    if len(rows) != 100 or len({row["case_id"] for row in rows}) != 100:
        raise CompactError("input bundle must contain 100 unique cases")
    check_reference_identity()

    model_start = time.perf_counter()
    if args.config in {"full", "truncated"}:
        model, tokenizer = load_torch_model(args.config)
        loader = TorchEmbeddingLoader(model, tokenizer, layer=8)
        model_kind = args.config
        model_files = [file_manifest(MODEL_DIR / "model.safetensors")] if args.config == "full" else [
            file_manifest(TRUNCATED_BUNDLE / "model.safetensors")
        ]
    else:
        onnx_model = ONNX_FP32_MODEL if args.config == "onnx_fp32" else ONNX_INT8_MODEL
        if not onnx_model.exists():
            raise CompactError(f"ONNX model not found: {onnx_model}")
        session = load_onnx_session(onnx_model, TORCH_THREADS)
        tokenizer = load_tokenizer(TRUNCATED_BUNDLE)
        loader = OnnxEmbeddingLoader(session, tokenizer)
        model_kind = args.config
        model_files = [file_manifest(onnx_model)]
    model_load_ms = (time.perf_counter() - model_start) * 1000.0
    cold_init_ms = (time.perf_counter() - PROCESS_START) * 1000.0
    aligner = make_sentence_aligner(loader)

    warmup_ms = None
    if not args.skip_warmup:
        warm_start = time.perf_counter()
        aligner.get_word_aligns(WARMUP_SOURCE, WARMUP_TARGET)
        warmup_ms = (time.perf_counter() - warm_start) * 1000.0

    run_start = time.perf_counter()
    predictions: list[dict[str, Any]] = []
    model_inputs: list[dict[str, Any]] = []
    raw_alignments: list[dict[str, Any]] = []
    for index, row in enumerate(rows, start=1):
        case_predictions, input_record, raw = run_case(
            row, aligner, loader, args.config, vectors_dir
        )
        predictions.extend(case_predictions)
        model_inputs.append(input_record)
        raw_alignments.append(raw)
        if index % 25 == 0:
            print(f"{args.config}: {index}/100", flush=True)
    run_wall_ms = (time.perf_counter() - run_start) * 1000.0
    peak_kb = peak_rss_kb()

    by_key: dict[tuple[str, str], list[dict[str, Any]]] = {}
    for prediction in predictions:
        by_key.setdefault((prediction["method"], prediction["policy"]), []).append(prediction)
    for (method, policy), records in sorted(by_key.items()):
        write_jsonl(out_dir / f"predictions-{method}-{policy}.jsonl", records)
    write_jsonl(out_dir / "raw-alignments.jsonl", raw_alignments)
    write_jsonl(out_dir / "model-inputs.jsonl", model_inputs)

    case_timings = [
        next(
            record["timing"]["case_total_ms"]
            for record in predictions
            if record["case_id"] == row["case_id"] and record["method"] == "argmax" and record["policy"] == "tap"
        )
        for row in rows
    ]
    preprocessing = [
        next(
            record["timing"]["preprocessing_ms"]
            for record in predictions
            if record["case_id"] == row["case_id"] and record["method"] == "argmax" and record["policy"] == "tap"
        )
        for row in rows
    ]
    alignment = [
        next(
            record["timing"]["alignment_joint_ms"]
            for record in predictions
            if record["case_id"] == row["case_id"] and record["method"] == "argmax" and record["policy"] == "tap"
        )
        for row in rows
    ]
    extraction = [
        record["timing"]["extraction_ms"]
        for record in predictions
        if record["method"] == "argmax" and record["policy"] == "tap"
    ]
    status_counts: dict[str, int] = {}
    for record in predictions:
        key = f"{record['method']}-{record['policy']}-{record['status']}"
        status_counts[key] = status_counts.get(key, 0) + 1

    bundle = bundle_bytes(args.config)
    manifest = {
        "schema_version": "aligner-compact-run-v1",
        "task": "ALIGNER-COMPACT-01",
        "configuration": args.config,
        "run_label": args.run_label,
        "status": "COMPLETE",
        "cases": len(rows),
        "unique_case_ids": len({row["case_id"] for row in rows}),
        "predictions": len(predictions),
        "prediction_counts": {f"{method}-{policy}": len(records) for (method, policy), records in sorted(by_key.items())},
        "status_counts": dict(sorted(status_counts.items())),
        "model": {
            "kind": model_kind,
            "files": model_files,
            "bundle": bundle,
            "weights_sha256": MODEL_SHA256 if args.config == "full" else None,
        },
        "runtime": {
            "python": sys.version.split()[0],
            "platform": platform.platform(),
            "machine": platform.machine(),
            "torch": torch.__version__,
            "threads": TORCH_THREADS,
            "interop_threads": 1,
        },
        "timing": {
            "process_start_to_model_loaded_ms": round(cold_init_ms, 3),
            "model_load_ms": round(model_load_ms, 3),
            "warmup_ms": None if warmup_ms is None else round(warmup_ms, 3),
            "run_wall_ms": round(run_wall_ms, 3),
            "case_total_ms": latency_stats(case_timings),
            "preprocessing_ms": latency_stats(preprocessing),
            "alignment_joint_ms": latency_stats(alignment),
            "extraction_ms": latency_stats(extraction),
        },
        "memory": {"peak_rss_kb": peak_kb},
        "inputs": {
            "input_bundle_sha256": INPUT_BUNDLE_SHA256,
            "cases_sha256": sha256_bytes(canonical_json([row["case_id"] for row in rows])),
        },
        "outputs": {
            "predictions": {
                f"{method}-{policy}": sha256_file(out_dir / f"predictions-{method}-{policy}.jsonl")
                for method, policy in sorted(by_key)
            },
            "raw_alignments": sha256_file(out_dir / "raw-alignments.jsonl"),
            "model_inputs": sha256_file(out_dir / "model-inputs.jsonl"),
        },
    }
    (out_dir / "run-manifest.json").write_text(
        json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({"status": "COMPLETE", "configuration": args.config, "cases": 100, "predictions": len(predictions)}, sort_keys=True))
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except CompactError as exc:
        print(f"BLOCKED: {exc}", file=sys.stderr)
        raise SystemExit(2)
