#!/usr/bin/env python3
"""B1: dataset-specific Bergamot wrapper around the frozen reference adapter.

Semantic behavior is delegated to the accepted reference implementation. This
wrapper changes only input path/hash, dataset identifiers, local output metadata
and the MT-only freeze. It must not run until the coordinator GO.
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
    check_hashes,
    localize_prediction,
    pair_mt_conflicts,
    sha256_bytes,
    sha256_text,
    validate_input,
    write_jsonl,
)

BASE_DIR = Path(__file__).resolve().parent
DEFAULT_INPUT = BASE_DIR.parent / "local-artifacts" / "final" / "generalization-input.jsonl"
BERGAMOT_EXP_REL = Path("experiments/06-integration/LEXICAL-EVAL/bergamot-desktop-01")


def load_reference(reference_worktree: Path):
    experiment_dir = reference_worktree / BERGAMOT_EXP_REL
    source = experiment_dir / "run_bergamot.py"
    if not source.exists():
        raise SystemExit(f"missing reference adapter: {source}")
    spec = importlib.util.spec_from_file_location("generalization_bergamot_reference", source)
    if spec is None or spec.loader is None:
        raise SystemExit(f"cannot load reference adapter: {source}")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module, experiment_dir


def reference_paths(reference_worktree: Path) -> tuple[dict[str, Path], list[str]]:
    exp = reference_worktree / BERGAMOT_EXP_REL
    paths = {
        "model": reference_worktree / ".bergamot-model" / "model.esen.intgemm.alphas.bin",
        "vocab": reference_worktree / ".bergamot-model" / "vocab.esen.spm",
        "shortlist": reference_worktree / ".bergamot-model" / "lex.50.50.esen.s2t.bin",
        "config": exp / "config.yml",
        "probe": reference_worktree / ".bergamot-src" / "build-native" / "app" / "bergamot_probe",
        "probe_source": exp / "bergamot_probe.cpp",
    }
    checks = {
        "model": (paths["model"], BERGAMOT_EVIDENCE["model_sha256"]),
        "vocab": (paths["vocab"], BERGAMOT_EVIDENCE["vocab_sha256"]),
        "shortlist": (paths["shortlist"], BERGAMOT_EVIDENCE["shortlist_sha256"]),
        "config": (paths["config"], BERGAMOT_EVIDENCE["config_sha256"]),
        "probe": (paths["probe"], BERGAMOT_EVIDENCE["probe_sha256"]),
        "probe_source": (paths["probe_source"], BERGAMOT_EVIDENCE["probe_source_sha256"]),
    }
    return paths, check_hashes(checks)


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--input", type=Path, default=DEFAULT_INPUT)
    parser.add_argument("--reference-worktree", type=Path, required=True)
    parser.add_argument("--output-dir", type=Path, required=True)
    parser.add_argument("--run-label", default="b1-run1")
    parser.add_argument("--check-only", action="store_true")
    args = parser.parse_args()

    bundle = validate_input(args.input)
    ref, bergamot_exp = load_reference(args.reference_worktree)
    paths, errors = reference_paths(args.reference_worktree)
    if errors:
        print(json.dumps({"status": "BLOCKED", "errors": errors}, indent=2))
        return 2

    if args.check_only:
        print(
            json.dumps(
                {
                    "status": "READY-FOR-INFERENCE",
                    "benchmark": BENCHMARK_ID,
                    "input_sha256": bundle["input_sha256"],
                    "records": bundle["records"],
                    "reference_commit": BERGAMOT_EVIDENCE["reference_commit"],
                    "probe": str(paths["probe"]),
                    "config": str(paths["config"]),
                    "output_dir": str(args.output_dir),
                    "semantic_reference_functions": [
                        "run_probe",
                        "native_extraction",
                        "html_extraction",
                        "make_prediction",
                    ],
                },
                ensure_ascii=False,
                sort_keys=True,
            )
        )
        return 0

    out_dir = args.output_dir
    out_dir.mkdir(parents=True, exist_ok=True)
    ref.EXPERIMENT_DIR = bergamot_exp.resolve()
    rows = bundle["rows"]
    line_hashes = bundle["line_hashes"]
    config_sha = BERGAMOT_EVIDENCE["config_sha256"]

    probes, meta, _, _ = ref.run_probe(paths["probe"], paths["config"], rows, out_dir)
    mt_rows = []
    by_sentence: dict[str, list[dict]] = {}
    for row, probe in zip(rows, probes):
        mt_text = probe["translation"]
        mt_sha = sha256_text(mt_text)
        record = {
            "case_id": row["case_id"],
            "sentence": row["sentence"],
            "mt_text": mt_text,
            "mt_sha256": mt_sha,
        }
        mt_rows.append(record)
        by_sentence.setdefault(row["sentence"], []).append(record)

    conflicts = pair_mt_conflicts(mt_rows)
    mt_only_path = out_dir / "mt-only.jsonl"
    write_jsonl(mt_only_path, mt_rows, canonical=True)
    if conflicts:
        (out_dir / "mt-pair-conflict.json").write_text(
            json.dumps({"status": "BLOCKED", "conflicts": conflicts}, indent=2) + "\n",
            encoding="utf-8",
        )
        print(json.dumps({"status": "BLOCKED", "conflicts": conflicts}, indent=2))
        return 2

    mt_manifest = {
        "schema_version": "generalization-mt-only-manifest-v1",
        "benchmark": BENCHMARK_ID,
        "dataset": DATASET,
        "status": "FROZEN",
        "input_sha256": INPUT_SHA256,
        "mt_only_sha256": sha256_bytes(mt_only_path.read_bytes()),
        "mt_only_bytes": len(mt_only_path.read_bytes()),
        "records": len(mt_rows),
        "source_reference": BERGAMOT_EVIDENCE,
        "model_evidence": {
            key: BERGAMOT_EVIDENCE[key]
            for key in ("model_sha256", "vocab_sha256", "shortlist_sha256", "config_sha256")
        },
        "pair_mt_identity": "PASS",
        "per_case_mt_sha256": {row["case_id"]: row["mt_sha256"] for row in mt_rows},
        "probe": {
            "model_load_ms": meta["model_load_ms"],
            "probe_wall_ms": meta["probe_wall_ms"],
            "peak_rss_kb": meta["peak_rss_kb"],
            "warmup": meta["warmup"],
        },
        "mt_only_fields": ["case_id", "sentence", "mt_text", "mt_sha256"],
    }
    (out_dir / "mt-manifest.json").write_text(
        json.dumps(mt_manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )

    mt_sha = sha256_bytes(mt_only_path.read_bytes())
    mt_provenance = {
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
        "note": "MT text and SHA-256 frozen by B1; no Bergamot rerun.",
    }
    native_predictions = []
    html_predictions = []
    native_errors = Counter()
    html_errors = Counter()
    model_inputs = []
    for row, probe in zip(rows, probes):
        native_start = time.perf_counter()
        native_span, native_error = ref.native_extraction(probe, *ref.make_request(row)[1:])
        native_ms = (time.perf_counter() - native_start) * 1000.0
        html_start = time.perf_counter()
        html_span, html_error = ref.html_extraction(probe)
        html_ms = (time.perf_counter() - html_start) * 1000.0
        if native_error:
            native_errors[native_error] += 1
        if html_error:
            html_errors[html_error] += 1
        native = ref.make_prediction(
            row, probe, line_hashes, ref.EXPERIMENT_NATIVE, ref.METHOD_NATIVE,
            native_span, native_error, probe["translate_ms"] + native_ms, meta["peak_rss_kb"],
            config_sha, INPUT_SHA256,
        )
        html = ref.make_prediction(
            row, probe, line_hashes, ref.EXPERIMENT_HTML, ref.METHOD_HTML,
            html_span, html_error, probe["total_ms"] + html_ms, meta["peak_rss_kb"],
            config_sha, INPUT_SHA256,
        )
        native_local = localize_prediction(native, method="native", input_sha256=INPUT_SHA256,
                                           case_sha256=line_hashes[row["case_id"]])
        html_local = localize_prediction(html, method="html", input_sha256=INPUT_SHA256,
                                         case_sha256=line_hashes[row["case_id"]])
        native_local["machine_translation"]["mt_provenance"] = dict(mt_provenance)
        html_local["machine_translation"]["mt_provenance"] = dict(mt_provenance)
        native_predictions.append(native_local)
        html_predictions.append(html_local)
        visible = ref.model_visible(row)
        model_inputs.append(
            {
                "case_id": row["case_id"],
                "input_mode": row["input_mode"],
                "sentence": row["sentence"],
                "sentence_sha256": sha256_text(row["sentence"]),
                "model_visible": visible,
                "model_input_sha256": sha256_bytes(
                    json.dumps(visible, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8")
                ),
                "span": row["tap"] if row["input_mode"] == "tap_only" else row["given_span"],
                "translation": probe["translation"],
                "translation_sha256": sha256_text(probe["translation"]),
                "source_tokens": probe["source_tokens"],
                "target_tokens": probe["target_tokens"],
                "alignments": probe["alignments"],
                "html_projection": probe["html_projection"],
            }
        )

    write_jsonl(out_dir / "predictions-native.jsonl", native_predictions, canonical=True)
    write_jsonl(out_dir / "predictions-html.jsonl", html_predictions, canonical=True)
    (out_dir / "model-inputs.jsonl").write_bytes(
        b"".join(
            json.dumps(item, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8") + b"\n"
            for item in model_inputs
        )
    )
    for name, predictions, errors in (
        ("native", native_predictions, native_errors),
        ("html", html_predictions, html_errors),
    ):
        manifest = {
            "schema_version": "generalization-bergamot-run-manifest-v1",
            "benchmark": BENCHMARK_ID,
            "dataset": DATASET,
            "status": "READY_FOR_MT_ANNOTATION",
            "method": name,
            "method_id": METHOD_IDS[name],
            "input_sha256": INPUT_SHA256,
            "mt_only_sha256": sha256_bytes(mt_only_path.read_bytes()),
            "reference_commit": BERGAMOT_EVIDENCE["reference_commit"],
            "model_sha256": BERGAMOT_EVIDENCE["model_sha256"],
            "config_sha256": BERGAMOT_EVIDENCE["config_sha256"],
            "probe_sha256": BERGAMOT_EVIDENCE["probe_sha256"],
            "attempted": len(rows),
            "emitted": len(predictions),
            "status_counts": dict(sorted(Counter(item["status"] for item in predictions).items())),
            "selection_error_counts": dict(sorted(errors.items())),
            "model_load_ms": meta["model_load_ms"],
            "probe_wall_ms": meta["probe_wall_ms"],
            "peak_rss_kb": meta["peak_rss_kb"],
            "latency_ms": ref.latency_stats([item["latency_ms"] for item in predictions]),
            "run_label": args.run_label,
        }
        (out_dir / f"run-manifest-{name}.json").write_text(
            json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
            encoding="utf-8",
        )
    print(
        json.dumps(
            {
                "status": "OK",
                "records": len(rows),
                "mt_only_sha256": sha256_bytes(mt_only_path.read_bytes()),
                "native_status": dict(sorted(Counter(item["status"] for item in native_predictions).items())),
                "html_status": dict(sorted(Counter(item["status"] for item in html_predictions).items())),
                "native_errors": dict(native_errors),
                "html_errors": dict(html_errors),
                "out_dir": str(out_dir),
            },
            ensure_ascii=False,
            sort_keys=True,
        )
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
