#!/usr/bin/env python3
"""Reference Bergamot adapter for the frozen lexical-eval v2 input.

The adapter reads only `v2/dev-input.jsonl`. It never reads
`dev-gold-draft.jsonl`, categories or checks. Gold is used only by the shared
independent validator, not by this adapter.

Two prediction files are produced because the frozen v3 contract defines two
separate methods:

  BERGAMOT-NATIVE-ALIGNMENT  -> alignment.method = bergamot_native
  BERGAMOT-HTML-PROJECTION   -> alignment.method = bergamot_html_projection

The probe (`bergamot_probe.cpp`) is a thin driver over the upstream Bergamot
C++ API. It translates the plain sentence once per case and preserves the
native soft-alignment matrix plus the upstream HTML projection produced by
wrapping the requested Spanish span in `<em>...</em>`.
"""
from __future__ import annotations

import argparse
import base64
import hashlib
import json
import math
import os
import platform
import re
import statistics
import subprocess
import sys
import time
from collections import Counter
from datetime import datetime, timezone
from pathlib import Path

INPUT_SHA256 = "55745bd11ce77c4159ac5ec80e54ef6848baedd35bdb69965c42f31d718b3725"
MODEL_SHA256 = "4aed7734152ae0045d1a69ae49c86cfda18f53c61f90e95e1d1de1c7c7c3b033"
EXPERIMENT_NATIVE = "BERGAMOT-NATIVE-ALIGNMENT"
EXPERIMENT_HTML = "BERGAMOT-HTML-PROJECTION"
METHOD_NATIVE = "bergamot_native"
METHOD_HTML = "bergamot_html_projection"
ENGINE_REVISION = "9271618ebbdc5d21ac4dc4df9e72beb7ce644774+local-build-compat-1"
ENGINE_VERSION = "bergamot-translator v1.9.56 (2781d73)"
NATIVE_OFFSET_CONVERSION = (
    "bergamot_native: UTF-8 token byte ranges -> Unicode code points -> UTF-16 "
    "code units; raw matrix P[target_token][source_token] preserved"
)
HTML_OFFSET_CONVERSION = (
    "bergamot_html_projection: upstream <em> projection in UTF-8; tag-stripped "
    "byte offsets -> Unicode code points -> UTF-16 code units"
)
EXPERIMENT_DIR = Path(__file__).resolve().parent
WORKTREE_ROOT = EXPERIMENT_DIR.parents[3]
V2_DIR = EXPERIMENT_DIR.parent / "v2"
DEFAULT_INPUT = V2_DIR / "dev-input.jsonl"
DEFAULT_PROBE = WORKTREE_ROOT / ".bergamot-src/build-native/app/bergamot_probe"
DEFAULT_CONFIG = EXPERIMENT_DIR / "config.yml"


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sha256_text(text: str) -> str:
    return sha256_bytes(text.encode("utf-8"))


def load_inputs(path: Path) -> tuple[list[dict], dict[str, str]]:
    raw_lines = [line for line in path.read_text(encoding="utf-8").splitlines() if line.strip()]
    rows = [json.loads(line) for line in raw_lines]
    line_hashes = {row["case_id"]: sha256_bytes(line.encode("utf-8")) for row, line in zip(rows, raw_lines)}
    return rows, line_hashes


def utf16_to_utf8_offset(sentence: str, offset: int) -> int:
    prefix = sentence.encode("utf-16-le")[: offset * 2].decode("utf-16-le")
    return len(prefix.encode("utf-8"))


def utf8_to_utf16_offset(text: str, offset: int) -> int:
    prefix = text.encode("utf-8")[:offset].decode("utf-8")
    return len(prefix.encode("utf-16-le")) // 2


def input_span(row: dict) -> dict:
    if row["input_mode"] == "tap_only":
        span = row["tap"]
    else:
        span = row["given_span"]
    return {
        "surface": span["surface"],
        "start": span["start_utf16"],
        "end": span["end_utf16"],
    }


def model_visible(row: dict) -> dict:
    tap = row["tap"]
    given = row.get("given_span") if row["input_mode"] == "given_span" else None
    value = {
        "given_span": (
            {
                "end_utf16": given["end_utf16"],
                "start_utf16": given["start_utf16"],
                "surface": given["surface"],
            }
            if given is not None
            else None
        ),
        "sentence": row["sentence"],
        "tap": {
            "end_utf16": tap["end_utf16"],
            "start_utf16": tap["start_utf16"],
            "surface": tap["surface"],
        },
    }
    return value


def model_input_hash(value: dict) -> str:
    encoded = json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8")
    return sha256_bytes(encoded)


def make_request(row: dict) -> tuple[str, int, int]:
    span = input_span(row)
    sentence = row["sentence"]
    start = utf16_to_utf8_offset(sentence, span["start"])
    end = utf16_to_utf8_offset(sentence, span["end"])
    if start >= end:
        raise ValueError(f"{row['case_id']}: empty source byte span")
    return row["case_id"], start, end


def request_line(case_id: str, start: int, end: int, sentence: str) -> str:
    return "\t".join([case_id, str(start), str(end), base64.b64encode(sentence.encode("utf-8")).decode("ascii")])


def trim_ascii_whitespace(data: bytes, start: int, end: int) -> tuple[int, int]:
    while start < end and data[start] in b" \t\n\r":
        start += 1
    while end > start and data[end - 1] in b" \t\n\r":
        end -= 1
    return start, end


def span_from_bytes(text: str, start: int, end: int) -> dict:
    data = text.encode("utf-8")
    surface = data[start:end].decode("utf-8")
    return {
        "surface": surface,
        "start": utf8_to_utf16_offset(text, start),
        "end": utf8_to_utf16_offset(text, end),
        "start_utf8": start,
        "end_utf8": end,
    }


def public_span(span: dict) -> dict:
    return {"surface": span["surface"], "start": span["start"], "end": span["end"]}


def native_extraction(probe: dict, span_start: int, span_end: int) -> tuple[dict | None, str | None]:
    source_text = probe["source_text"]
    tokens = [token for token in probe["source_tokens"] if token["begin"] < span_end and token["end"] > span_start]
    if not tokens:
        return None, "NO_SOURCE_TOKEN_OVERLAP"

    sentence_indexes = sorted({token["sentence"] for token in tokens})
    if len(sentence_indexes) != 1:
        return None, "MULTI_SENTENCE_SPAN"
    sentence_index = sentence_indexes[0]

    selected_source_words = {token["word"] for token in tokens if token["sentence"] == sentence_index}
    target_tokens = [token for token in probe["target_tokens"] if token["sentence"] == sentence_index]
    matrix = probe["alignments"][sentence_index]
    if len(matrix) != len(target_tokens):
        return None, "ALIGNMENT_SHAPE_MISMATCH"

    source_token_count = sum(1 for token in probe["source_tokens"] if token["sentence"] == sentence_index)
    if any(len(row) != source_token_count for row in matrix):
        return None, "ALIGNMENT_SHAPE_MISMATCH"

    candidates = []
    for token, row in zip(target_tokens, matrix):
        if not token["surface"].strip() or not row:
            continue
        argmax_source = max(range(len(row)), key=lambda index: row[index])
        if argmax_source in selected_source_words:
            candidates.append(token)
    if not candidates:
        return None, "NO_ALIGNED_TARGET_TOKEN"

    begin = min(token["begin"] for token in candidates)
    end = max(token["end"] for token in candidates)
    target_text = probe["translation"]
    begin, end = trim_ascii_whitespace(target_text.encode("utf-8"), begin, end)
    if begin >= end:
        return None, "EMPTY_TARGET_SPAN"
    return span_from_bytes(target_text, begin, end), None


def html_extraction(probe: dict) -> tuple[dict | None, str | None]:
    if probe.get("html_error"):
        return None, "HTML_RESTORE_ERROR"
    if not probe.get("html_source_matches", False):
        return None, "HTML_SOURCE_MISMATCH"
    projection = probe.get("html_projection")
    if not projection:
        return None, "HTML_PROJECTION_MISSING"

    text = probe["translation"]
    projection_bytes = projection.encode("utf-8")
    text_bytes = text.encode("utf-8")
    open_tag = b"<em>"
    close_tag = b"</em>"
    open_pos = projection_bytes.find(open_tag)
    close_pos = projection_bytes.find(close_tag, open_pos + len(open_tag)) if open_pos >= 0 else -1
    if open_pos < 0 or close_pos < 0:
        return None, "HTML_TAG_NOT_PROJECTED"

    inner = projection_bytes[open_pos + len(open_tag):close_pos]
    if b"<" in inner or b">" in inner:
        return None, "HTML_NESTED_TAGS"
    if not inner.strip():
        return None, "EMPTY_TARGET_SPAN"

    stripped = projection_bytes.replace(open_tag, b"").replace(close_tag, b"")
    if stripped == text_bytes:
        start = len(projection_bytes[:open_pos].replace(open_tag, b"").replace(close_tag, b""))
        end = start + len(inner)
    else:
        start = text_bytes.find(inner)
        if start < 0 or text_bytes.find(inner, start + 1) >= 0:
            return None, "HTML_OFFSET_MISMATCH"
        end = start + len(inner)

    start, end = trim_ascii_whitespace(text_bytes, start, end)
    if start >= end or text_bytes[start:end] != inner.strip():
        return None, "HTML_OFFSET_MISMATCH"
    return span_from_bytes(text, start, end), None


def alignment_evidence(probe: dict) -> dict:
    sentences = []
    for index, matrix in enumerate(probe["alignments"]):
        source_tokens = [token["surface"] for token in probe["source_tokens"] if token["sentence"] == index]
        target_tokens = [token["surface"] for token in probe["target_tokens"] if token["sentence"] == index]
        sentences.append(
            {
                "sentence_index": index,
                "source_tokens": source_tokens,
                "target_tokens": target_tokens,
                "matrix": matrix,
            }
        )
    return {
        "format": "bergamot-soft-alignment-v1",
        "matrix_orientation": "P[target_token][source_token] = p(source_token | target_token)",
        "sentences": sentences,
    }


def raw_output_native(probe: dict, selection_error: str | None) -> dict:
    return {
        "engine": "bergamot-translator",
        "method": METHOD_NATIVE,
        "translation": probe["translation"],
        "source_text": probe["source_text"],
        "source_tokens": probe["source_tokens"],
        "target_tokens": probe["target_tokens"],
        "alignments": probe["alignments"],
        "translate_ms": probe["translate_ms"],
        "selection_error": selection_error,
    }


def raw_output_html(probe: dict, selection_error: str | None) -> dict:
    return {
        "engine": "bergamot-translator",
        "method": METHOD_HTML,
        "translation": probe["translation"],
        "html_projection": probe["html_projection"],
        "html_error": probe.get("html_error"),
        "total_ms": probe["total_ms"],
        "selection_error": selection_error,
    }


def make_prediction(
    row: dict,
    probe: dict,
    line_hashes: dict[str, str],
    experiment_id: str,
    method: str,
    target_span: dict | None,
    selection_error: str | None,
    latency_ms: float,
    peak_rss_kb: int,
    config_sha256: str,
    input_sha256: str,
) -> dict:
    source = input_span(row)
    translation = probe["translation"]
    offset_conversion = NATIVE_OFFSET_CONVERSION if method == METHOD_NATIVE else HTML_OFFSET_CONVERSION
    if method == METHOD_NATIVE:
        raw_alignment = alignment_evidence(probe)
        html_projection = None
        raw_output = raw_output_native(probe, selection_error)
    else:
        raw_alignment = None
        html_projection = probe["html_projection"]
        raw_output = raw_output_html(probe, selection_error)

    machine_translation = {
        "text": translation,
        "sha256": sha256_text(translation),
        "source_language": "es",
        "target_language": "en",
        "coordinate_system": "utf16_code_units",
        "offset_conversion": offset_conversion,
        "raw_alignment": raw_alignment,
        "html_projection": html_projection,
        "extracted_target_spans": [public_span(target_span)] if target_span else [],
    }
    primary = (
        {
            "translation": target_span["surface"],
            "source_mwe_span": None,
            "target_en_span": public_span(target_span),
            "score": None,
        }
        if target_span
        else None
    )
    alignment = {
        "method": method,
        "source_kind": "tap" if row["input_mode"] == "tap_only" else "given_span",
        "source_span": source,
        "discovered_mwe_span": None,
        "target_en_span": public_span(target_span) if target_span else None,
        "source_coordinate_system": "utf16_code_units",
        "target_coordinate_system": "utf16_code_units",
        "offset_conversion": offset_conversion,
        "evidence_status": "PRESENT" if target_span else "MISSING",
        "scoring": {
            "mwe_discovery": "NOT_APPLICABLE_GIVEN" if row["input_mode"] == "given_span" else "UNSCORED",
            "target_en_alignment": "NOT_EVALUATED",
            "na_reason": "english_gold_not_annotated",
        },
    }
    return {
        "schema_version": "lexical-eval-prediction-v3",
        "case_id": row["case_id"],
        "experiment_id": experiment_id,
        "engine": {
            "name": "bergamot-translator",
            "revision": ENGINE_REVISION,
            "runtime": (
                f"{ENGINE_VERSION}; native macOS arm64; int8shiftAlphaAll; "
                "cpu-threads=1; beam-size=1; alignment=soft"
            ),
            "model_sha256": MODEL_SHA256,
            "config_sha256": config_sha256,
        },
        "input": {
            "dataset": "lexical-eval-dev-v2",
            "input_mode": row["input_mode"],
            "input_sha256": input_sha256,
            "case_sha256": line_hashes[row["case_id"]],
            "model_input_sha256": model_input_hash(model_visible(row)),
        },
        "raw_output": raw_output,
        "machine_translation": machine_translation,
        "extracted": {"primary": primary, "alternatives": []},
        "status": "OK" if target_span else "ABSTAIN",
        "error": None,
        "latency_ms": round(latency_ms, 3),
        "memory": {"peak_rss_kb": peak_rss_kb},
        "alignment": alignment,
    }


def validate_probe_record(row: dict, probe: dict) -> None:
    if probe.get("case_id") != row["case_id"]:
        raise RuntimeError(f"{row['case_id']}: probe case_id mismatch")
    if probe.get("error"):
        raise RuntimeError(f"{row['case_id']}: translation error: {probe['error']}")
    translation = probe.get("translation")
    if not isinstance(translation, str) or not translation:
        raise RuntimeError(f"{row['case_id']}: empty translation")
    if probe.get("source_text") != row["sentence"]:
        raise RuntimeError(f"{row['case_id']}: probe source text differs from frozen sentence")
    if probe.get("html_error"):
        raise RuntimeError(f"{row['case_id']}: HTML restore error: {probe['html_error']}")
    if not probe.get("html_projection"):
        raise RuntimeError(f"{row['case_id']}: empty HTML projection")
    if not isinstance(probe.get("alignments"), list):
        raise RuntimeError(f"{row['case_id']}: missing alignment matrices")


def parse_stderr(text: str) -> tuple[float | None, int | None]:
    load_match = re.search(r"MODEL_LOAD_MS=([0-9.]+)", text)
    rss_match = re.search(r"PEAK_RSS_KB=(\d+)", text)
    return (
        float(load_match.group(1)) if load_match else None,
        int(rss_match.group(1)) if rss_match else None,
    )


def run_probe(
    probe_path: Path, config_path: Path, rows: list[dict], output_dir: Path
) -> tuple[list[dict], dict, str, str]:
    requests = []
    warmup = request_line("__WARMUP__", 0, 4, "Hola mundo.")
    requests.append(warmup)
    for row in rows:
        case_id, start, end = make_request(row)
        requests.append(request_line(case_id, start, end, row["sentence"]))
    payload = ("\n".join(requests) + "\n").encode("utf-8")

    start = time.perf_counter()
    started_utc = datetime.now(timezone.utc).isoformat()
    proc = subprocess.run(
        [str(probe_path), "--model-config-paths", str(config_path)],
        input=payload,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        cwd=str(EXPERIMENT_DIR),
        check=False,
    )
    elapsed_ms = (time.perf_counter() - start) * 1000.0
    ended_utc = datetime.now(timezone.utc).isoformat()
    if proc.returncode != 0:
        raise RuntimeError(
            f"probe exited {proc.returncode}\n--- stderr ---\n{proc.stderr.decode('utf-8', 'replace')}"
        )
    stdout = proc.stdout.decode("utf-8")
    stderr = proc.stderr.decode("utf-8", "replace")
    (output_dir / "raw-probe.jsonl").write_text(stdout, encoding="utf-8")
    (output_dir / "probe-stderr.txt").write_text(stderr, encoding="utf-8")

    output_lines = [line for line in stdout.splitlines() if line.strip()]
    if not output_lines:
        raise RuntimeError("probe produced no output")
    parsed = [json.loads(line) for line in output_lines]
    if parsed[0].get("case_id") != "__WARMUP__":
        raise RuntimeError("probe did not return the warmup record first")
    warmup_record = parsed[0]
    if warmup_record.get("error"):
        raise RuntimeError(f"warmup translation failed: {warmup_record['error']}")
    if not warmup_record.get("html_projection"):
        raise RuntimeError("warmup HTML projection failed")

    real = parsed[1:]
    if len(real) != len(rows):
        raise RuntimeError(f"probe returned {len(real)} records for {len(rows)} cases")
    by_id = {record["case_id"]: record for record in real}
    expected_ids = [row["case_id"] for row in rows]
    if set(by_id) != set(expected_ids):
        missing = sorted(set(expected_ids) - set(by_id))
        extra = sorted(set(by_id) - set(expected_ids))
        raise RuntimeError(f"probe case mismatch; missing={missing} extra={extra}")
    ordered = [by_id[case_id] for case_id in expected_ids]
    for row, probe in zip(rows, ordered):
        validate_probe_record(row, probe)

    model_load_ms, peak_rss_kb = parse_stderr(stderr)
    if model_load_ms is None or peak_rss_kb is None:
        raise RuntimeError("probe did not report MODEL_LOAD_MS/PEAK_RSS_KB")
    meta = {
        "run_started_utc": started_utc,
        "run_ended_utc": ended_utc,
        "probe_wall_ms": round(elapsed_ms, 3),
        "model_load_ms": round(model_load_ms, 3),
        "peak_rss_kb": peak_rss_kb,
        "warmup": True,
        "warmup_case": warmup,
        "warmup_translate_ms": warmup_record.get("translate_ms"),
        "warmup_total_ms": warmup_record.get("total_ms"),
    }
    return ordered, meta, stdout, stderr


def latency_stats(values: list[float]) -> dict:
    if not values:
        return {}
    ordered = sorted(values)
    p95_index = max(0, math.ceil(0.95 * len(ordered)) - 1)
    return {
        "count": len(ordered),
        "p50_ms": round(statistics.median(ordered), 3),
        "p95_ms": round(ordered[p95_index], 3),
        "min_ms": round(min(ordered), 3),
        "max_ms": round(max(ordered), 3),
        "mean_ms": round(statistics.fmean(ordered), 3),
        "p95_method": "nearest-rank",
    }


def write_jsonl(path: Path, records: list[dict]) -> None:
    path.write_text(
        "".join(json.dumps(record, ensure_ascii=False, separators=(",", ":")) + "\n" for record in records),
        encoding="utf-8",
    )


def build_manifest(
    experiment_id: str,
    method: str,
    predictions_path: Path,
    model_inputs_path: Path,
    raw_probe_path: Path,
    rows: list[dict],
    predictions: list[dict],
    meta: dict,
    input_sha256: str,
    config_sha256: str,
    probe_path: Path,
    adapter_path: Path,
    selection_errors: Counter,
) -> dict:
    latencies = [record["latency_ms"] for record in predictions]
    statuses = Counter(record["status"] for record in predictions)
    return {
        "experiment_id": experiment_id,
        "status": "READY FOR INDEPENDENT DESKTOP REVIEW",
        "dataset": "lexical-eval-dev-v2",
        "input_sha256": input_sha256,
        "method": method,
        "engine": {
            "name": "bergamot-translator",
            "revision": ENGINE_REVISION,
            "version": ENGINE_VERSION,
            "runtime": "native macOS arm64; int8shiftAlphaAll; cpu-threads=1; beam-size=1; alignment=soft",
            "license": "MPL-2.0",
        },
        "model_sha256": MODEL_SHA256,
        "config_sha256": config_sha256,
        "probe_sha256": sha256_bytes(probe_path.read_bytes()),
        "probe_source_sha256": sha256_bytes((EXPERIMENT_DIR / "bergamot_probe.cpp").read_bytes()),
        "adapter_sha256": sha256_bytes(adapter_path.read_bytes()),
        "protocol": {
            "plain_translation_input": "exact frozen sentence; no prompt",
            "html_input": "exact frozen sentence with the requested source span wrapped in <em>...</em>",
            "html_options": {"substituteInlineTagsWithSpaces": False},
            "native_rule": (
                "source span -> overlapping source subword tokens; for each target subword choose "
                "argmax source subword from P[target][source]; keep target tokens whose argmax is selected; "
                "take the minimal contiguous byte range and trim ASCII whitespace"
            ),
            "html_rule": (
                "upstream bergamot HTML::restore with the native soft matrix; extract text between the "
                "single <em> and </em>; map tag-free bytes to the plain translation"
            ),
            "mwe_policy": "no custom MWE detector; discovered_mwe_span is always null",
            "gold_policy": "gold is never read by the adapter",
            "offset_conversion": NATIVE_OFFSET_CONVERSION if method == METHOD_NATIVE else HTML_OFFSET_CONVERSION,
        },
        "run": {
            "case_count": len(rows),
            "attempted": len(rows),
            "emitted": len(predictions),
            "status_counts": dict(sorted(statuses.items())),
            "selection_error_counts": dict(sorted(selection_errors.items())),
            "model_loaded_once": True,
            "warmup": meta["warmup"],
            "warmup_translate_ms": meta["warmup_translate_ms"],
            "warmup_total_ms": meta["warmup_total_ms"],
            "model_load_ms": meta["model_load_ms"],
            "probe_wall_ms": meta["probe_wall_ms"],
            "peak_rss_kb": meta["peak_rss_kb"],
            "run_started_utc": meta["run_started_utc"],
            "run_ended_utc": meta["run_ended_utc"],
        },
        "latency": latency_stats(latencies),
        "outputs": {
            "predictions_sha256": sha256_bytes(predictions_path.read_bytes()),
            "model_inputs_sha256": sha256_bytes(model_inputs_path.read_bytes()),
            "raw_probe_sha256": sha256_bytes(raw_probe_path.read_bytes()),
        },
        "environment": {
            "host": platform.node(),
            "platform": platform.platform(),
            "machine": platform.machine(),
            "python": sys.version.split()[0],
            "cpu_threads": 1,
        },
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", type=Path, default=DEFAULT_INPUT)
    parser.add_argument("--probe", type=Path, default=DEFAULT_PROBE)
    parser.add_argument("--config", type=Path, default=DEFAULT_CONFIG)
    parser.add_argument("--output-dir", type=Path, default=EXPERIMENT_DIR)
    parser.add_argument("--case-ids", default="", help="comma-separated subset; empty means all 120")
    parser.add_argument("--run-label", default="full")
    args = parser.parse_args()

    if not args.input.exists():
        raise SystemExit(f"missing input: {args.input}")
    if not args.probe.exists():
        raise SystemExit(f"missing probe: {args.probe}")
    if not args.config.exists():
        raise SystemExit(f"missing config: {args.config}")

    rows, line_hashes = load_inputs(args.input)
    actual_input_sha = sha256_bytes(args.input.read_bytes())
    if actual_input_sha != INPUT_SHA256:
        raise SystemExit(f"input SHA-256 changed: {actual_input_sha}")

    if args.case_ids.strip():
        wanted = [case_id.strip() for case_id in args.case_ids.split(",") if case_id.strip()]
        by_id = {row["case_id"]: row for row in rows}
        missing = [case_id for case_id in wanted if case_id not in by_id]
        if missing:
            raise SystemExit(f"unknown case ids: {missing}")
        rows = [by_id[case_id] for case_id in wanted]

    args.output_dir.mkdir(parents=True, exist_ok=True)
    config_sha256 = sha256_bytes(args.config.read_bytes())
    ordered_probes, meta, _, _ = run_probe(args.probe, args.config, rows, args.output_dir)

    native_predictions = []
    html_predictions = []
    native_errors = Counter()
    html_errors = Counter()
    model_input_records = []
    for row, probe in zip(rows, ordered_probes):
        native_start = time.perf_counter()
        native_span, native_error = native_extraction(probe, *make_request(row)[1:])
        native_ms = (time.perf_counter() - native_start) * 1000.0
        html_start = time.perf_counter()
        html_span, html_error = html_extraction(probe)
        html_ms = (time.perf_counter() - html_start) * 1000.0
        if native_error:
            native_errors[native_error] += 1
        if html_error:
            html_errors[html_error] += 1

        native_predictions.append(
            make_prediction(
                row,
                probe,
                line_hashes,
                EXPERIMENT_NATIVE,
                METHOD_NATIVE,
                native_span,
                native_error,
                probe["translate_ms"] + native_ms,
                meta["peak_rss_kb"],
                config_sha256,
                INPUT_SHA256,
            )
        )
        html_predictions.append(
            make_prediction(
                row,
                probe,
                line_hashes,
                EXPERIMENT_HTML,
                METHOD_HTML,
                html_span,
                html_error,
                probe["total_ms"] + html_ms,
                meta["peak_rss_kb"],
                config_sha256,
                INPUT_SHA256,
            )
        )
        visible = model_visible(row)
        model_input_records.append(
            {
                "case_id": row["case_id"],
                "input_mode": row["input_mode"],
                "sentence": row["sentence"],
                "sentence_sha256": sha256_text(row["sentence"]),
                "span_surface": input_span(row)["surface"],
                "span_start_utf16": input_span(row)["start"],
                "span_end_utf16": input_span(row)["end"],
                "span_start_utf8": make_request(row)[1],
                "span_end_utf8": make_request(row)[2],
                "model_visible": visible,
                "model_input_sha256": model_input_hash(visible),
                "source_text": probe["source_text"],
                "source_tokens": probe["source_tokens"],
                "translation": probe["translation"],
                "translation_sha256": sha256_text(probe["translation"]),
                "html_projection": probe["html_projection"],
            }
        )

    predictions_native_path = args.output_dir / "predictions-native.jsonl"
    predictions_html_path = args.output_dir / "predictions-html.jsonl"
    model_inputs_path = args.output_dir / "model-inputs.jsonl"
    raw_probe_path = args.output_dir / "raw-probe.jsonl"
    write_jsonl(predictions_native_path, native_predictions)
    write_jsonl(predictions_html_path, html_predictions)
    write_jsonl(model_inputs_path, model_input_records)

    manifest_native = build_manifest(
        EXPERIMENT_NATIVE,
        METHOD_NATIVE,
        predictions_native_path,
        model_inputs_path,
        raw_probe_path,
        rows,
        native_predictions,
        meta,
        INPUT_SHA256,
        config_sha256,
        args.probe,
        Path(__file__).resolve(),
        native_errors,
    )
    manifest_html = build_manifest(
        EXPERIMENT_HTML,
        METHOD_HTML,
        predictions_html_path,
        model_inputs_path,
        raw_probe_path,
        rows,
        html_predictions,
        meta,
        INPUT_SHA256,
        config_sha256,
        args.probe,
        Path(__file__).resolve(),
        html_errors,
    )
    manifest_native["run_label"] = args.run_label
    manifest_html["run_label"] = args.run_label
    (args.output_dir / "run-manifest-native.json").write_text(
        json.dumps(manifest_native, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    (args.output_dir / "run-manifest-html.json").write_text(
        json.dumps(manifest_html, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )

    print(
        json.dumps(
            {
                "run_label": args.run_label,
                "cases": len(rows),
                "native_status": dict(sorted(Counter(r["status"] for r in native_predictions).items())),
                "html_status": dict(sorted(Counter(r["status"] for r in html_predictions).items())),
                "native_errors": dict(native_errors),
                "html_errors": dict(html_errors),
                "model_load_ms": meta["model_load_ms"],
                "peak_rss_kb": meta["peak_rss_kb"],
            },
            indent=2,
        )
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
