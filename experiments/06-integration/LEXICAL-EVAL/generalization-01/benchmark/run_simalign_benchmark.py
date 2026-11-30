#!/usr/bin/env python3
"""B2: dataset-specific SimAlign wrapper around the frozen reference adapter.

The wrapper delegates tokenization, upstream inference, extraction and evidence
generation to the accepted reference module. It changes only input paths/hashes,
dataset identifiers, MT provenance and local output metadata. Run only after GO.
"""

from __future__ import annotations

import argparse
import importlib.util
import json
import sys
import time
from collections import Counter
from pathlib import Path

from benchmark_common import (
    BERGAMOT_EVIDENCE,
    BENCHMARK_ID,
    DATASET,
    INPUT_SHA256,
    METHOD_IDS,
    SIMALIGN_EVIDENCE,
    check_hashes,
    localize_prediction,
    sha256_bytes,
    sha256_file,
)

BASE_DIR = Path(__file__).resolve().parent
SIMALIGN_EXP_REL = Path("experiments/06-integration/LEXICAL-EVAL/simalign-desktop-01")


def reference_paths(reference_worktree: Path) -> tuple[dict[str, Path], list[str]]:
    exp = reference_worktree / SIMALIGN_EXP_REL
    paths = {
        "model": exp / ".model-cache" / "bert-base-multilingual-cased" / "model.safetensors",
        "protocol": exp / "protocol.json",
        "requirements": exp / "requirements.lock",
        "venv_python": exp / ".venv" / "bin" / "python",
    }
    checks = {
        "model": (paths["model"], SIMALIGN_EVIDENCE["model_sha256"]),
        "protocol": (paths["protocol"], SIMALIGN_EVIDENCE["protocol_sha256"]),
        "requirements": (paths["requirements"], SIMALIGN_EVIDENCE["requirements_sha256"]),
    }
    return paths, check_hashes(checks)


def load_reference(reference_worktree: Path):
    exp = reference_worktree / SIMALIGN_EXP_REL
    sys.path.insert(0, str(exp))
    source = exp / "simalign_adapter.py"
    spec = importlib.util.spec_from_file_location("generalization_simalign_reference", source)
    if spec is None or spec.loader is None:
        raise SystemExit(f"cannot load reference adapter: {source}")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module, exp


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--input", type=Path, required=True)
    parser.add_argument("--metadata", type=Path, required=True)
    parser.add_argument("--reference-worktree", type=Path, required=True)
    parser.add_argument("--model-dir", type=Path, required=True)
    parser.add_argument("--output-dir", type=Path, required=True)
    parser.add_argument("--run-label", default="b2-run1")
    parser.add_argument("--warmup", action="store_true", default=False)
    parser.add_argument("--check-only", action="store_true")
    args = parser.parse_args()

    paths, errors = reference_paths(args.reference_worktree)
    if errors:
        print(json.dumps({"status": "BLOCKED", "errors": errors}, indent=2))
        return 2
    if not args.input.exists() or not args.metadata.exists():
        raise SystemExit("missing alignment input or metadata")
    metadata = json.loads(args.metadata.read_text(encoding="utf-8"))
    alignment_bytes = args.input.read_bytes()
    alignment_sha = sha256_bytes(alignment_bytes)
    if metadata.get("alignment_input_sha256") != alignment_sha:
        raise SystemExit("alignment input hash does not match metadata")
    if metadata.get("input_sha256") != INPUT_SHA256:
        raise SystemExit("benchmark input hash mismatch")
    mt_sha = metadata.get("mt_only_sha256")
    if not mt_sha:
        raise SystemExit("metadata missing mt_only_sha256")

    if args.check_only:
        print(
            json.dumps(
                {
                    "status": "READY-FOR-INFERENCE",
                    "benchmark": BENCHMARK_ID,
                    "alignment_input_sha256": alignment_sha,
                    "mt_only_sha256": mt_sha,
                    "records": metadata.get("cases") and len(metadata["cases"]),
                    "reference_commit": SIMALIGN_EVIDENCE["reference_commit"],
                    "model_dir": str(args.model_dir),
                    "output_dir": str(args.output_dir),
                },
                ensure_ascii=False,
                sort_keys=True,
            )
        )
        return 0

    import torch

    ref, simalign_exp = load_reference(args.reference_worktree)
    model_path = args.model_dir / "model.safetensors"
    if not model_path.exists() or sha256_file(model_path) != SIMALIGN_EVIDENCE["model_sha256"]:
        raise SystemExit("mBERT weights hash mismatch")
    protocol_sha = SIMALIGN_EVIDENCE["protocol_sha256"]
    ref.BERGAMOT_PROVENANCE = {
        "source_experiment_id": "GENERALIZATION-01-B-B1",
        "source_file": "mt-only.jsonl",
        "source_file_sha256": mt_sha,
        "bergamot_engine": {
            "name": "bergamot-translator",
            "revision": BERGAMOT_EVIDENCE["engine_revision"],
            "version": BERGAMOT_EVIDENCE["engine_version"],
            "model_sha256": BERGAMOT_EVIDENCE["model_sha256"],
            "config_sha256": BERGAMOT_EVIDENCE["config_sha256"],
        },
        "note": "MT text and SHA-256 copied unchanged from frozen B1; Bergamot was not rerun.",
    }
    torch.set_num_threads(ref.TORCH_THREADS)
    try:
        torch.set_num_interop_threads(1)
    except RuntimeError:
        pass
    torch.manual_seed(0)

    engine = ref.engine_object(protocol_sha)
    process_start = time.perf_counter()
    try:
        aligner, model_load_ms, loaded_at = ref.load_aligner(args.model_dir)
    except Exception as exc:  # noqa: BLE001
        print(f"BLOCKED: SimAlign model loading failed: {type(exc).__name__}: {exc}", file=sys.stderr)
        return 2
    tokenizer = aligner.embed_loader.tokenizer
    if getattr(tokenizer, "do_lower_case", False):
        raise SystemExit("mBERT tokenizer unexpectedly lowercases input")
    warmup_ms = None
    if args.warmup:
        start = time.perf_counter()
        aligner.get_word_aligns(
            ["El", "gato", "duerme", "en", "la", "casa", "."],
            ["The", "cat", "sleeps", "in", "the", "house", "."],
        )
        warmup_ms = round((time.perf_counter() - start) * 1000.0, 3)

    records = [json.loads(line) for line in alignment_bytes.decode("utf-8").splitlines()]
    out_dir: Path = args.output_dir
    out_dir.mkdir(parents=True, exist_ok=True)
    outputs: dict[str, list[dict]] = {"inter": [], "itermax": []}
    raw_alignments = []
    model_inputs = []
    failures = []
    for record in records:
        try:
            case_outputs, model_input, raw = ref.process_case(
                record, metadata, aligner, tokenizer, engine, protocol_sha
            )
        except Exception as exc:  # noqa: BLE001
            failures.append({"case_id": record["case_id"], "error": f"{type(exc).__name__}: {exc}"})
            continue
        for key in ("inter", "itermax"):
            localized = localize_prediction(
                case_outputs[key],
                method="argmax" if key == "inter" else "itermax",
                input_sha256=INPUT_SHA256,
                case_sha256=metadata["cases"][record["case_id"]]["case_sha256"],
            )
            localized["machine_translation"]["mt_provenance"] = dict(ref.BERGAMOT_PROVENANCE)
            outputs[key].append(localized)
        raw_alignments.append(raw)
        model_inputs.append(model_input)

    for key, filename in (
        ("inter", "predictions-argmax.jsonl"),
        ("itermax", "predictions-itermax.jsonl"),
    ):
        payload = b"".join(
            json.dumps(item, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8") + b"\n"
            for item in outputs[key]
        )
        (out_dir / filename).write_bytes(payload)
    (out_dir / "raw-alignments.jsonl").write_bytes(
        b"".join(
            json.dumps(item, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8") + b"\n"
            for item in raw_alignments
        )
    )
    (out_dir / "model-inputs.jsonl").write_bytes(
        b"".join(
            json.dumps(item, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8") + b"\n"
            for item in model_inputs
        )
    )

    method_stats = {}
    for key, method_id in (("inter", METHOD_IDS["argmax"]), ("itermax", METHOD_IDS["itermax"])):
        latencies = [item["latency_ms"] for item in outputs[key]]
        prep = [item["alignment"].get("timing", {}).get("preprocessing_ms") for item in outputs[key]]
        align = [item["alignment"].get("timing", {}).get("alignment_joint_ms") for item in outputs[key]]
        extract = [item["alignment"].get("timing", {}).get("lexical_extraction_ms") for item in outputs[key]]
        prep = [value for value in prep if value is not None]
        align = [value for value in align if value is not None]
        extract = [value for value in extract if value is not None]
        method_stats[method_id] = {
            "status_counts": dict(sorted(Counter(item["status"] for item in outputs[key]).items())),
            "latency_ms": ref.latency_stats(latencies),
            "preprocessing_ms": ref.latency_stats(prep),
            "alignment_joint_ms": ref.latency_stats(align),
            "lexical_extraction_ms": ref.latency_stats(extract),
        }
    model_bytes = sum(path.stat().st_size for path in args.model_dir.iterdir() if path.is_file())
    summary = {
        "schema_version": "generalization-simalign-summary-v1",
        "benchmark": BENCHMARK_ID,
        "dataset": DATASET,
        "run_label": args.run_label,
        "records": len(records),
        "emitted": {METHOD_IDS["argmax"]: len(outputs["inter"]), METHOD_IDS["itermax"]: len(outputs["itermax"])},
        "methods": method_stats,
        "cold_init_ms": round((loaded_at - process_start) * 1000.0, 3),
        "model_load_ms": model_load_ms,
        "warmup_ms": warmup_ms,
        "peak_rss_kb": ref.peak_rss_kb(),
        "failures": failures,
        "alignment_input_sha256": alignment_sha,
        "mt_only_sha256": mt_sha,
        "protocol_sha256": protocol_sha,
        "model_bundle_bytes": model_bytes,
    }
    (out_dir / "summary.json").write_text(
        json.dumps(summary, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    manifest = {
        "schema_version": "generalization-simalign-run-manifest-v1",
        "benchmark": BENCHMARK_ID,
        "dataset": DATASET,
        "status": "READY_FOR_PREDICTION_ANNOTATION",
        "run_label": args.run_label,
        "input_sha256": INPUT_SHA256,
        "alignment_input_sha256": alignment_sha,
        "mt_only_sha256": mt_sha,
        "reference_commit": SIMALIGN_EVIDENCE["reference_commit"],
        "upstream_commit": SIMALIGN_EVIDENCE["upstream_commit"],
        "model_revision": SIMALIGN_EVIDENCE["model_revision"],
        "model_sha256": SIMALIGN_EVIDENCE["model_sha256"],
        "protocol_sha256": protocol_sha,
        "records": len(records),
        "attempted": len(records),
        "emitted": {METHOD_IDS["argmax"]: len(outputs["inter"]), METHOD_IDS["itermax"]: len(outputs["itermax"])},
        "cold_init_ms": summary["cold_init_ms"],
        "model_load_ms": model_load_ms,
        "warmup_ms": warmup_ms,
        "peak_rss_kb": summary["peak_rss_kb"],
        "model_bundle_bytes": model_bytes,
        "methods": method_stats,
        "failures": failures,
    }
    (out_dir / "run-manifest-simalign.json").write_text(
        json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({"status": "OK", "records": len(records), "emitted": summary["emitted"]}, sort_keys=True))
    return 0


if __name__ == "__main__":
    sys.exit(main())
