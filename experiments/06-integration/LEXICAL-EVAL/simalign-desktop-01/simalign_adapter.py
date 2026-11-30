#!/usr/bin/env python3
"""Run SimAlign on frozen Bergamot translations.

The adapter reads only the gold-free alignment input and case metadata. It
never reads gold, prior extracted spans, prior alignment matrices or prior
statuses. Machine translation text is copied byte-for-byte from the frozen
Bergamot HTML prediction file.
"""

from __future__ import annotations

import argparse
import json
import os
import platform
import resource
import statistics
import subprocess
import sys
import time
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

import torch

from simalign_core import (
    OFFSET_CONVERSION,
    TOKENIZER_DESCRIPTION,
    InputError,
    InvalidEvidence,
    canonical_json,
    ensure_unique_case_ids,
    extract_target_span,
    is_lexical,
    model_input_sha256,
    overlapping_source_indices,
    parse_source_span,
    sha256_bytes,
    sha256_text,
    tokenize,
    utf16_len,
    utf16_slice,
    verify_frozen_mt,
)

BASE_DIR = Path(__file__).resolve().parent
MODEL_DIR = BASE_DIR / ".model-cache" / "bert-base-multilingual-cased"
MODEL_SHA256 = "876f584f15ebf14887dec17539c114bb99a032e96b9e72507a51c41e205337fc"
MODEL_WEIGHTS_BYTES = 714290682
SIMALIGN_COMMIT = "ca1932a3655e54880f6f92b73c59100c171c31da"
SIMALIGN_TREE = "5f99f17bc68db5d525e960644f6457c21e00f14b"
MBERT_REVISION = "3f076fdb1ab68d5b2880cb87a0886f315b8146f8"
DEV_INPUT_SHA256 = "55745bd11ce77c4159ac5ec80e54ef6848baedd35bdb69965c42f31d718b3725"
BERGAMOT_HTML_SHA256 = "39f497c489add2e1a5f2eb174aa408069f025a1e464df8c848949de9a7a1f2c3"
EXPERIMENT_IDS = {
    "inter": ("SIMALIGN-ARGMAX-01", "simalign_argmax"),
    "itermax": ("SIMALIGN-ITERMAX-01", "simalign_itermax"),
}
EXPECTED_CASES = 120
MAX_LENGTH = 512
TORCH_THREADS = 8

BERGAMOT_PROVENANCE = {
    "source_experiment_id": "BERGAMOT-HTML-PROJECTION",
    "source_file": "experiments/06-integration/LEXICAL-EVAL/bergamot-desktop-01/predictions-html.jsonl",
    "source_file_sha256": BERGAMOT_HTML_SHA256,
    "bergamot_engine": {
        "name": "bergamot-translator",
        "revision": "9271618ebbdc5d21ac4dc4df9e72beb7ce644774+local-build-compat-1",
        "version": "v1.9.56 2781d73 2024-05-12 09:38:56 +0100",
        "model_sha256": "4aed7734152ae0045d1a69ae49c86cfda18f53c61f90e95e1d1de1c7c7c3b033",
        "config_sha256": "c4e1236fa6e936350c3f4a47c20ac76cb82a2a185a323c0c1ce063f79eee7b1f",
    },
    "note": "MT text and SHA-256 copied unchanged; Bergamot was not rerun.",
}


def utc_now() -> str:
    return datetime.now(timezone.utc).isoformat().replace("+00:00", "Z")


def peak_rss_kb() -> int:
    value = int(resource.getrusage(resource.RUSAGE_SELF).ru_maxrss)
    return value if sys.platform != "darwin" else value // 1024


def read_jsonl(path: Path) -> list[dict[str, Any]]:
    data = path.read_bytes()
    if not data.endswith(b"\n"):
        raise RuntimeError(f"{path}: file does not end with a newline")
    lines = data.split(b"\n")[:-1]
    if any(not line for line in lines):
        raise RuntimeError(f"{path}: empty JSONL line")
    return [json.loads(line.decode("utf-8")) for line in lines]


def file_sha256(path: Path) -> str:
    import hashlib

    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def percentile(values: list[float], p: float) -> float:
    if not values:
        return 0.0
    ordered = sorted(values)
    import math

    index = max(0, math.ceil(p / 100.0 * len(ordered)) - 1)
    return ordered[index]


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


def load_aligner(model_dir: Path) -> tuple[Any, float, float]:
    from simalign import SentenceAligner

    if not model_dir.exists():
        raise RuntimeError(f"pinned local mBERT snapshot not found: {model_dir}")
    started = time.perf_counter()
    aligner = SentenceAligner(
        model=str(model_dir),
        token_type="bpe",
        matching_methods="ai",
        distortion=0.0,
        device="cpu",
        layer=8,
    )
    loaded = time.perf_counter()
    return aligner, (loaded - started) * 1000.0, loaded


def encode_for_model(tokenizer: Any, tokens: list[dict[str, Any]]) -> dict[str, Any]:
    surfaces = [token["surface"] for token in tokens]
    encoded = tokenizer(
        surfaces,
        is_split_into_words=True,
        add_special_tokens=True,
        truncation=False,
        padding=False,
        return_attention_mask=True,
    )
    input_ids = list(encoded["input_ids"])
    subtokens = tokenizer.convert_ids_to_tokens(input_ids)
    lengths = [len(tokenizer.tokenize(surface)) for surface in surfaces]
    if sum(lengths) + 2 != len(input_ids):
        raise InvalidEvidence(
            "BERT word-to-subtoken count does not match the encoded input length"
        )
    if any(length == 0 for length in lengths):
        raise InvalidEvidence("a token produced zero BERT subtokens")
    return {
        "input_ids": input_ids,
        "subtokens": subtokens,
        "word_ids": list(encoded.word_ids()),
        "subtokens_per_word": lengths,
        "length": len(input_ids),
        "max_length": int(getattr(tokenizer, "model_max_length", MAX_LENGTH)),
        "truncated": len(input_ids) > MAX_LENGTH,
        "special_tokens": 2,
    }


def engine_object(protocol_sha256: str) -> dict[str, Any]:
    return {
        "name": "simalign+mbert-base-multilingual-cased",
        "revision": (
            f"simalign@{SIMALIGN_COMMIT}; "
            f"google-bert/bert-base-multilingual-cased@{MBERT_REVISION}; layer=8"
        ),
        "runtime": (
            f"Python {platform.python_version()}; PyTorch {torch.__version__} "
            f"(CPU, float32, {TORCH_THREADS} threads); macOS arm64"
        ),
        "model_sha256": MODEL_SHA256,
        "config_sha256": protocol_sha256,
    }


def make_base_record(
    record: dict[str, Any],
    metadata: dict[str, Any],
    method_key: str,
    engine: dict[str, Any],
    latency_ms: float,
    peak_kb: int,
) -> dict[str, Any]:
    experiment_id, method_id = EXPERIMENT_IDS[method_key]
    case_id = record["case_id"]
    case_meta = metadata["cases"][case_id]
    return {
        "schema_version": "simalign-prediction-v1",
        "case_id": case_id,
        "experiment_id": experiment_id,
        "engine": dict(engine),
        "input": {
            "dataset": "lexical-eval-dev-v2",
            "input_mode": record["input_mode"],
            "input_sha256": metadata["input_sha256"],
            "case_sha256": case_meta["case_sha256"],
            "model_input_sha256": case_meta["model_input_sha256"],
            "alignment_input_sha256": metadata["alignment_input_sha256"],
            "alignment_case_sha256": case_meta["alignment_case_sha256"],
        },
        "raw_output": None,
        "machine_translation": {
            "text": record["mt_text"],
            "sha256": record["mt_sha256"],
            "source_language": "es",
            "target_language": "en",
            "coordinate_system": "utf16_code_units",
            "offset_conversion": OFFSET_CONVERSION,
            "raw_alignment": None,
            "html_projection": None,
            "extracted_target_spans": [],
            "mt_provenance": dict(BERGAMOT_PROVENANCE),
        },
        "extracted": {"primary": None, "alternatives": []},
        "status": "ERROR",
        "error": None,
        "latency_ms": round(latency_ms, 3),
        "memory": {"peak_rss_kb": peak_kb},
        "alignment": {
            "method": method_id,
            "source_kind": "tap" if record["input_mode"] == "tap_only" else "given_span",
            "source_span": None,
            "discovered_mwe_span": None,
            "target_en_span": None,
            "source_coordinate_system": "utf16_code_units",
            "target_coordinate_system": "utf16_code_units",
            "offset_conversion": OFFSET_CONVERSION,
            "evidence_status": "MISSING",
            "scoring": {
                "mwe_discovery": (
                    "UNSCORED" if record["input_mode"] == "tap_only" else "NOT_APPLICABLE_GIVEN"
                ),
                "target_en_alignment": "NOT_EVALUATED",
                "na_reason": "english_gold_not_annotated",
            },
            "abstention_reason": None,
            "timing": {},
            "source_token_indices": [],
            "linked_target_indices": [],
            "linked_target_surfaces": [],
            "retained_target_indices": [],
            "retained_target_surfaces": [],
            "raw_alignment_sha256": None,
        },
    }


def make_error_record(
    record: dict[str, Any],
    metadata: dict[str, Any],
    method_key: str,
    engine: dict[str, Any],
    status: str,
    code: str,
    message: str,
    latency_ms: float,
    peak_kb: int,
    source_span: dict[str, Any] | None = None,
) -> dict[str, Any]:
    out = make_base_record(record, metadata, method_key, engine, latency_ms, peak_kb)
    out["status"] = status
    out["error"] = {"code": code, "message": message}
    if source_span is not None:
        out["alignment"]["source_span"] = source_span
    return out


def source_and_target_evidence(
    record: dict[str, Any],
) -> tuple[dict[str, Any], list[dict[str, Any]], list[dict[str, Any]]]:
    source_span = parse_source_span(
        record["sentence"],
        record["given_span"] if record["input_mode"] == "given_span" else record["tap"],
        "selected source span",
    )
    source_tokens = tokenize(record["sentence"])
    target_tokens = tokenize(record["mt_text"])
    source_indices = overlapping_source_indices(
        source_tokens, source_span["start"], source_span["end"]
    )
    if not source_indices:
        raise InputError("selected source span overlaps no source token")
    if not any(is_lexical(source_tokens[index]["surface"]) for index in source_indices):
        raise InputError("selected source span overlaps no lexical source token")
    return source_span, source_tokens, target_tokens


def process_case(
    record: dict[str, Any],
    metadata: dict[str, Any],
    aligner: Any,
    tokenizer: Any,
    engine: dict[str, Any],
    protocol_sha256: str,
) -> tuple[dict[str, dict[str, Any]], dict[str, Any], dict[str, Any]]:
    case_start = time.perf_counter()
    case_id = record["case_id"]
    try:
        verify_frozen_mt(record)
    except InputError as exc:
        raise InputError(f"{case_id}: {exc} in alignment input") from exc
    if sha256_bytes(canonical_json(record)) != metadata["cases"][case_id]["alignment_case_sha256"]:
        raise InputError(f"{case_id}: changed alignment input record")

    prep_start = time.perf_counter()
    try:
        source_span, source_tokens, target_tokens = source_and_target_evidence(record)
    except (InputError, InvalidEvidence) as exc:
        elapsed = (time.perf_counter() - case_start) * 1000.0
        records = {
            key: make_error_record(
                record,
                metadata,
                key,
                engine,
                "INVALID",
                "INVALID_SOURCE_INPUT",
                str(exc),
                elapsed,
                peak_rss_kb(),
            )
            for key in EXPERIMENT_IDS
        }
        model_input = {"case_id": case_id, "error": {"code": "INVALID_SOURCE_INPUT", "message": str(exc)}}
        raw = {"case_id": case_id, "error": {"code": "INVALID_SOURCE_INPUT", "message": str(exc)}}
        return records, model_input, raw

    source_indices = overlapping_source_indices(
        source_tokens, source_span["start"], source_span["end"]
    )
    source_model_input = encode_for_model(tokenizer, source_tokens)
    target_model_input = encode_for_model(tokenizer, target_tokens)
    if source_model_input["truncated"] or target_model_input["truncated"]:
        elapsed = (time.perf_counter() - case_start) * 1000.0
        message = (
            f"model input exceeds {MAX_LENGTH} tokens: "
            f"source={source_model_input['length']}, target={target_model_input['length']}"
        )
        records = {
            key: make_error_record(
                record,
                metadata,
                key,
                engine,
                "ERROR",
                "MODEL_INPUT_TRUNCATION",
                message,
                elapsed,
                peak_rss_kb(),
                source_span,
            )
            for key in EXPERIMENT_IDS
        }
        model_input = {
            "case_id": case_id,
            "source_model_input": source_model_input,
            "target_model_input": target_model_input,
            "truncated": True,
        }
        raw = {"case_id": case_id, "error": {"code": "MODEL_INPUT_TRUNCATION", "message": message}}
        return records, model_input, raw
    prep_ms = (time.perf_counter() - prep_start) * 1000.0

    model_input = {
        "case_id": case_id,
        "sentence": record["sentence"],
        "mt_text": record["mt_text"],
        "source_span": source_span,
        "source_tokens": source_tokens,
        "target_tokens": target_tokens,
        "source_token_indices": source_indices,
        "source_model_input": source_model_input,
        "target_model_input": target_model_input,
        "tokenizer": TOKENIZER_DESCRIPTION,
    }

    align_start = time.perf_counter()
    try:
        upstream = aligner.get_word_aligns(
            [token["surface"] for token in source_tokens],
            [token["surface"] for token in target_tokens],
        )
    except Exception as exc:  # noqa: BLE001 - record inference failure honestly
        elapsed = (time.perf_counter() - case_start) * 1000.0
        records = {
            key: make_error_record(
                record,
                metadata,
                key,
                engine,
                "ERROR",
                "INFERENCE_FAILURE",
                f"{type(exc).__name__}: {exc}",
                elapsed,
                peak_rss_kb(),
                source_span,
            )
            for key in EXPERIMENT_IDS
        }
        raw = {"case_id": case_id, "error": {"code": "INFERENCE_FAILURE", "message": str(exc)}}
        return records, model_input, raw
    align_ms = (time.perf_counter() - align_start) * 1000.0

    if set(upstream) != {"inter", "itermax"}:
        elapsed = (time.perf_counter() - case_start) * 1000.0
        message = f"upstream returned keys {sorted(upstream)}; expected inter/itermax"
        records = {
            key: make_error_record(
                record,
                metadata,
                key,
                engine,
                "INVALID",
                "INVALID_ALIGNMENT_OUTPUT",
                message,
                elapsed,
                peak_rss_kb(),
                source_span,
            )
            for key in EXPERIMENT_IDS
        }
        raw = {"case_id": case_id, "error": {"code": "INVALID_ALIGNMENT_OUTPUT", "message": message}}
        return records, model_input, raw

    token_tables = {
        "source": [{k: token[k] for k in ("index", "surface", "start_utf16", "end_utf16")} for token in source_tokens],
        "target": [{k: token[k] for k in ("index", "surface", "start_utf16", "end_utf16")} for token in target_tokens],
    }
    outputs: dict[str, dict[str, Any]] = {}
    raw_methods: dict[str, Any] = {}
    for method_key in ("inter", "itermax"):
        extract_start = time.perf_counter()
        try:
            extraction = extract_target_span(
                record["mt_text"],
                target_tokens,
                upstream[method_key],
                len(source_tokens),
                source_indices,
            )
        except (InputError, InvalidEvidence) as exc:
            elapsed = (time.perf_counter() - case_start) * 1000.0
            outputs[method_key] = make_error_record(
                record,
                metadata,
                method_key,
                engine,
                "INVALID",
                "INVALID_OUTPUT_EVIDENCE",
                str(exc),
                elapsed,
                peak_rss_kb(),
                source_span,
            )
            raw_methods[method_key] = {
                "pairs": upstream[method_key],
                "error": {"code": "INVALID_OUTPUT_EVIDENCE", "message": str(exc)},
            }
            continue
        extract_ms = (time.perf_counter() - extract_start) * 1000.0
        elapsed = (time.perf_counter() - case_start) * 1000.0
        raw_alignment = {
            "aligner": "simalign",
            "upstream_commit": SIMALIGN_COMMIT,
            "method_key": method_key,
            "pairs": upstream[method_key],
            "all_pairs": upstream[method_key],
            "source_tokens": token_tables["source"],
            "target_tokens": token_tables["target"],
        }
        raw_alignment_sha = sha256_bytes(canonical_json(raw_alignment))
        out = make_base_record(
            record, metadata, method_key, engine, elapsed, peak_rss_kb()
        )
        out["raw_output"] = {
            "aligner": "simalign",
            "method_key": method_key,
            "pairs": upstream[method_key],
            "source_tokens": token_tables["source"],
            "target_tokens": token_tables["target"],
        }
        out["machine_translation"]["raw_alignment"] = raw_alignment
        out["alignment"]["source_span"] = source_span
        out["alignment"]["source_token_indices"] = source_indices
        out["alignment"]["linked_target_indices"] = extraction["linked_target_indices"]
        out["alignment"]["linked_target_surfaces"] = extraction["linked_target_surfaces"]
        out["alignment"]["retained_target_indices"] = extraction["retained_target_indices"]
        out["alignment"]["retained_target_surfaces"] = extraction["retained_target_surfaces"]
        out["alignment"]["raw_alignment_sha256"] = raw_alignment_sha
        out["alignment"]["abstention_reason"] = extraction["abstention_reason"]
        out["alignment"]["timing"] = {
            "preprocessing_ms": round(prep_ms, 3),
            "alignment_joint_ms": round(align_ms, 3),
            "lexical_extraction_ms": round(extract_ms, 3),
            "case_total_ms": round(elapsed, 3),
            "note": "alignment_joint_ms is the shared one-call SimAlign forward for both methods; not a per-method inference time",
        }
        if extraction["status"] == "OK":
            span = extraction["target_span"]
            out["status"] = "OK"
            out["machine_translation"]["extracted_target_spans"] = [span]
            out["extracted"]["primary"] = {
                "translation": span["surface"],
                "source_mwe_span": None,
                "target_en_span": span,
                "score": None,
            }
            out["alignment"]["target_en_span"] = span
            out["alignment"]["evidence_status"] = "PRESENT"
        else:
            out["status"] = "ABSTAIN"
            out["alignment"]["evidence_status"] = "MISSING"
            out["alignment"]["abstention_reason"] = extraction["abstention_reason"]
        outputs[method_key] = out
        raw_methods[method_key] = {
            "pairs": upstream[method_key],
            "linked_target_indices": extraction["linked_target_indices"],
            "linked_target_surfaces": extraction["linked_target_surfaces"],
            "trimmed_leading_punctuation_indices": extraction["trimmed_leading_punctuation_indices"],
            "trimmed_trailing_punctuation_indices": extraction["trimmed_trailing_punctuation_indices"],
            "retained_target_indices": extraction["retained_target_indices"],
            "retained_target_surfaces": extraction["retained_target_surfaces"],
            "status": extraction["status"],
            "abstention_reason": extraction["abstention_reason"],
            "target_span": extraction["target_span"],
        }

    raw = {
        "case_id": case_id,
        "input_mode": record["input_mode"],
        "source_span": source_span,
        "source_tokens": token_tables["source"],
        "target_tokens": token_tables["target"],
        "selected_source_token_indices": source_indices,
        "mt_text": record["mt_text"],
        "mt_sha256": record["mt_sha256"],
        "methods": raw_methods,
    }
    return outputs, model_input, raw


def semantic_projection(record: dict[str, Any]) -> dict[str, Any]:
    value = json.loads(json.dumps(record, ensure_ascii=False))
    value.pop("latency_ms", None)
    value.pop("memory", None)
    value.get("alignment", {}).pop("timing", None)
    return value


def compare_hashes(records: list[dict[str, Any]]) -> str:
    return sha256_bytes(
        canonical_json([semantic_projection(record) for record in records])
    )


def public_model_size(model_dir: Path) -> dict[str, int]:
    files = {}
    total = 0
    for path in sorted(model_dir.rglob("*")):
        if path.is_file() and ".cache" not in path.parts:
            size = path.stat().st_size
            files[path.name] = size
            total += size
    return {"files": files, "total_bytes": total, "weights_bytes": MODEL_WEIGHTS_BYTES}


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--alignment-input", type=Path, default=BASE_DIR / "alignment-input.jsonl"
    )
    parser.add_argument(
        "--case-metadata", type=Path, default=BASE_DIR / "alignment-case-metadata.json"
    )
    parser.add_argument("--model-dir", type=Path, default=MODEL_DIR)
    parser.add_argument("--protocol", type=Path, default=BASE_DIR / "protocol.json")
    parser.add_argument("--out-dir", type=Path, default=BASE_DIR)
    parser.add_argument("--run-label", default="full")
    parser.add_argument(
        "--case-ids",
        default=None,
        help="comma-separated subset for smoke; default all cases in the input",
    )
    parser.add_argument("--warmup", action="store_true", default=False)
    args = parser.parse_args()

    torch.set_num_threads(TORCH_THREADS)
    try:
        torch.set_num_interop_threads(1)
    except RuntimeError:
        pass
    torch.manual_seed(0)

    alignment_bytes = args.alignment_input.read_bytes()
    alignment_sha = sha256_bytes(alignment_bytes)
    metadata = json.loads(args.case_metadata.read_text(encoding="utf-8"))
    if metadata["alignment_input_sha256"] != alignment_sha:
        raise RuntimeError(
            f"alignment-input SHA-256 {alignment_sha} != metadata "
            f"{metadata['alignment_input_sha256']}"
        )
    if metadata["input_sha256"] != DEV_INPUT_SHA256:
        raise RuntimeError("metadata frozen input hash mismatch")

    protocol_bytes = args.protocol.read_bytes()
    protocol_sha = sha256_bytes(protocol_bytes)
    protocol = json.loads(protocol_bytes)
    if protocol["model"]["weights_sha256"] != MODEL_SHA256:
        raise RuntimeError("protocol model hash mismatch")
    if protocol["frozen_inputs"]["alignment_input"]["sha256"] != alignment_sha:
        raise RuntimeError("protocol alignment-input hash mismatch")
    weights_path = args.model_dir / protocol["model"]["weights_file"]
    if not weights_path.exists():
        raise RuntimeError(f"model weights missing: {weights_path}")
    if file_sha256(weights_path) != MODEL_SHA256:
        raise RuntimeError("model weights SHA-256 mismatch")

    records = read_jsonl(args.alignment_input)
    if len(records) != EXPECTED_CASES:
        raise RuntimeError(f"alignment input has {len(records)} records; expected {EXPECTED_CASES}")
    ids = ensure_unique_case_ids(records)
    if len(ids) != EXPECTED_CASES:
        raise RuntimeError("alignment input does not contain 120 cases")
    selected_ids = None
    if args.case_ids:
        selected_ids = [item.strip() for item in args.case_ids.split(",") if item.strip()]
        unknown = set(selected_ids) - set(ids)
        if unknown:
            raise RuntimeError(f"unknown case IDs: {sorted(unknown)}")
        records = [record for record in records if record["case_id"] in set(selected_ids)]
        if [record["case_id"] for record in records] != [
            case_id for case_id in ids if case_id in set(selected_ids)
        ]:
            raise RuntimeError("selected case order changed")

    started_at = utc_now()
    process_start = time.perf_counter()
    engine = engine_object(protocol_sha)
    try:
        aligner, model_load_ms, model_loaded_at = load_aligner(args.model_dir)
    except Exception as exc:  # noqa: BLE001
        print(
            f"BLOCKED: model loading failed: {type(exc).__name__}: {exc}",
            file=sys.stderr,
        )
        return 2
    tokenizer = aligner.embed_loader.tokenizer
    if getattr(tokenizer, "do_lower_case", False):
        raise RuntimeError("mBERT tokenizer unexpectedly lowercases input")
    cold_init_ms = (model_loaded_at - process_start) * 1000.0
    warmup_ms = None
    if args.warmup:
        warm_start = time.perf_counter()
        aligner.get_word_aligns(
            ["El", "gato", "duerme", "en", "la", "casa", "."],
            ["The", "cat", "sleeps", "in", "the", "house", "."],
        )
        warmup_ms = round((time.perf_counter() - warm_start) * 1000.0, 3)

    out_dir: Path = args.out_dir
    out_dir.mkdir(parents=True, exist_ok=True)
    outputs: dict[str, list[dict[str, Any]]] = {key: [] for key in EXPERIMENT_IDS}
    model_inputs: list[dict[str, Any]] = []
    raw_alignments: list[dict[str, Any]] = []
    failures: list[dict[str, Any]] = []

    for record in records:
        case_id = record["case_id"]
        try:
            case_outputs, model_input, raw = process_case(
                record, metadata, aligner, tokenizer, engine, protocol_sha
            )
        except Exception as exc:  # noqa: BLE001 - preserve a per-case failure
            failures.append(
                {"case_id": case_id, "code": "ADAPTER_EXCEPTION", "message": f"{type(exc).__name__}: {exc}"}
            )
            case_outputs = {
                key: make_error_record(
                    record,
                    metadata,
                    key,
                    engine,
                    "INVALID",
                    "ADAPTER_EXCEPTION",
                    f"{type(exc).__name__}: {exc}",
                    0.0,
                    peak_rss_kb(),
                )
                for key in EXPERIMENT_IDS
            }
            model_input = {
                "case_id": case_id,
                "error": {"code": "ADAPTER_EXCEPTION", "message": str(exc)},
            }
            raw = {"case_id": case_id, "error": {"code": "ADAPTER_EXCEPTION", "message": str(exc)}}
        for key, output in case_outputs.items():
            outputs[key].append(output)
        model_inputs.append(model_input)
        raw_alignments.append(raw)

    prediction_hashes = {}
    for key, filename in (
        ("inter", "predictions-argmax.jsonl"),
        ("itermax", "predictions-itermax.jsonl"),
    ):
        path = out_dir / filename
        payload = b"".join(canonical_json(record) + b"\n" for record in outputs[key])
        path.write_bytes(payload)
        prediction_hashes[filename] = sha256_bytes(payload)
    (out_dir / "model-inputs.jsonl").write_bytes(
        b"".join(canonical_json(record) + b"\n" for record in model_inputs)
    )
    (out_dir / "raw-alignments.jsonl").write_bytes(
        b"".join(canonical_json(record) + b"\n" for record in raw_alignments)
    )

    finished_at = utc_now()
    total_elapsed_ms = (time.perf_counter() - process_start) * 1000.0
    method_summaries = {}
    for key, records_out in outputs.items():
        experiment_id, method_id = EXPERIMENT_IDS[key]
        status_counts = {status: 0 for status in ("OK", "ABSTAIN", "ERROR", "INVALID")}
        abstention_reasons: dict[str, int] = {}
        latencies = []
        prep = []
        align = []
        extract = []
        for record in records_out:
            status_counts[record["status"]] = status_counts.get(record["status"], 0) + 1
            latencies.append(record["latency_ms"])
            timing = record["alignment"].get("timing", {})
            if "preprocessing_ms" in timing:
                prep.append(timing["preprocessing_ms"])
                align.append(timing["alignment_joint_ms"])
                extract.append(timing["lexical_extraction_ms"])
            if record["status"] == "ABSTAIN":
                reason = record["alignment"].get("abstention_reason") or "UNKNOWN"
                abstention_reasons[reason] = abstention_reasons.get(reason, 0) + 1
        method_summaries[experiment_id] = {
            "method": method_id,
            "attempted": len(records),
            "emitted": len(records_out),
            "unique_case_ids": len({record["case_id"] for record in records_out}),
            "status_counts": status_counts,
            "abstention_reasons": abstention_reasons,
            "latency_ms": latency_stats(latencies),
            "preprocessing_ms": latency_stats(prep),
            "alignment_joint_ms": latency_stats(align),
            "lexical_extraction_ms": latency_stats(extract),
            "semantic_sha256": compare_hashes(records_out),
        }

    summary = {
        "schema_version": "simalign-run-summary-v1",
        "experiment_id": "SIMALIGN-DESKTOP-01",
        "run_label": args.run_label,
        "started_at_utc": started_at,
        "finished_at_utc": finished_at,
        "records": len(records),
        "selected_case_ids": selected_ids,
        "methods": method_summaries,
        "cold_init_ms": round(cold_init_ms, 3),
        "model_load_ms": round(model_load_ms, 3),
        "warmup_ms": warmup_ms,
        "total_elapsed_ms": round(total_elapsed_ms, 3),
        "peak_rss_kb": peak_rss_kb(),
        "model_size": public_model_size(args.model_dir),
        "failures": failures,
        "protocol_sha256": protocol_sha,
        "alignment_input_sha256": alignment_sha,
        "prediction_file_sha256": prediction_hashes,
        "notes": [
            "Both methods are returned by one get_word_aligns call; alignment_joint_ms is shared and must not be reported as two independent inference times.",
            "MT text and SHA-256 are copied from frozen Bergamot evidence; Bergamot was not rerun.",
            "No gold, prior extracted spans, prior alignment matrices or prior statuses were read by the adapter.",
            "Statuses are prediction outcomes, not accuracy.",
        ],
    }
    (out_dir / "summary.json").write_bytes(
        json.dumps(summary, ensure_ascii=False, sort_keys=True, indent=2).encode("utf-8")
        + b"\n"
    )

    run_manifest = {
        "schema_version": "simalign-run-manifest-v1",
        "experiment_id": "SIMALIGN-DESKTOP-01",
        "run_label": args.run_label,
        "command": " ".join([sys.executable, *sys.argv]),
        "cwd": str(Path.cwd()),
        "started_at_utc": started_at,
        "finished_at_utc": finished_at,
        "git": {
            "base_commit": protocol["base_commit"],
            "branch": protocol["branch"],
            "head_at_run": subprocess.run(
                ["git", "rev-parse", "HEAD"],
                check=False,
                capture_output=True,
                text=True,
            ).stdout.strip(),
            "status_porcelain_before_run": subprocess.run(
                ["git", "status", "--porcelain"],
                check=False,
                capture_output=True,
                text=True,
            ).stdout.splitlines(),
        },
        "host": {
            "platform": platform.platform(),
            "machine": platform.machine(),
            "cpu_count": os.cpu_count(),
            "python": platform.python_version(),
            "torch": torch.__version__,
            "torch_threads": TORCH_THREADS,
        },
        "model": {
            "repo_id": protocol["model"]["repo_id"],
            "revision": protocol["model"]["revision"],
            "weights_sha256": MODEL_SHA256,
            "weights_bytes": MODEL_WEIGHTS_BYTES,
            "model_dir": str(args.model_dir),
            "loading": protocol["upstream"]["loading"],
            "compatibility_patches": protocol["upstream"]["compatibility_patches"],
        },
        "hashes": {
            "protocol_sha256": protocol_sha,
            "dev_input_sha256": DEV_INPUT_SHA256,
            "bergamot_html_sha256": BERGAMOT_HTML_SHA256,
            "alignment_input_sha256": alignment_sha,
            "prediction_files": prediction_hashes,
        },
        "records": {
            "attempted": len(records),
            "emitted": len(outputs["inter"]),
            "unique_case_ids": len({record["case_id"] for record in outputs["inter"]}),
            "selected_case_ids": selected_ids,
        },
        "methods": method_summaries,
        "cold_init_ms": round(cold_init_ms, 3),
        "warmup_ms": warmup_ms,
        "peak_rss_kb": peak_rss_kb(),
        "timing_note": "warm per-case latency includes shared joint alignment; preprocessing, joint alignment and extraction are reported separately",
        "validation_status": "pending local validator",
    }
    (out_dir / "run-manifest.json").write_bytes(
        json.dumps(run_manifest, ensure_ascii=False, sort_keys=True, indent=2).encode("utf-8")
        + b"\n"
    )

    print(
        json.dumps(
            {
                "status": "OK",
                "run_label": args.run_label,
                "out_dir": str(out_dir),
                "records": len(records),
                "cold_init_ms": round(cold_init_ms, 3),
                "peak_rss_kb": peak_rss_kb(),
                "methods": {
                    experiment: {
                        "status_counts": summary["methods"][experiment]["status_counts"],
                        "latency_ms": summary["methods"][experiment]["latency_ms"],
                    }
                    for experiment in summary["methods"]
                },
            },
            ensure_ascii=False,
            sort_keys=True,
        )
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
