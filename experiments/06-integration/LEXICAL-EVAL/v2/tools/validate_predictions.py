#!/usr/bin/env python3
"""Minimal semantic validator for lexical-evaluation prediction v3 records.

JSON Schema cannot express cross-field rules such as experiment/method
compatibility, input-mode/source-kind compatibility, OK-with-primary, or
extracted-span/alignment-span identity. This module adds those checks and never
assigns translation or alignment correctness. EXACT/PARTIAL/MISSING belong to
the independent scorer and scoring schema, not to predictions.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import pathlib
import sys

try:
    from jsonschema import Draft202012Validator, FormatChecker
except ImportError as error:  # pragma: no cover
    raise SystemExit("jsonschema is required; install requirements-dev.txt") from error

ROOT = pathlib.Path(__file__).resolve().parent.parent
PREDICTION_SCHEMA = ROOT / "schemas/predictions-v3.schema.json"
SCORING_SCHEMA = ROOT / "schemas/scoring-v1.schema.json"
INPUT_PATH = ROOT / "dev-input.jsonl"
GOLD_PATH = ROOT / "dev-gold-draft.jsonl"
EXPECTED_INPUT_SHA = "55745bd11ce77c4159ac5ec80e54ef6848baedd35bdb69965c42f31d718b3725"
EXPERIMENT_METHOD = {
    "DICT-XS-DESKTOP-01": "not_applicable",
    "DICTIONARY-BASELINE-01": "not_applicable",
    "BERGAMOT-NATIVE-ALIGNMENT": "bergamot_native",
    "BERGAMOT-HTML-PROJECTION": "bergamot_html_projection",
}
INPUT_SOURCE_KIND = {"tap_only": "tap", "given_span": "given_span"}
BERGAMOT_IDS = {"BERGAMOT-NATIVE-ALIGNMENT", "BERGAMOT-HTML-PROJECTION"}
LEXICAL_IDS = {"DICT-XS-DESKTOP-01", "DICTIONARY-BASELINE-01"}


def sha256_text(text: str) -> str:
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


def load_jsonl(path: pathlib.Path) -> list[dict]:
    return [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines() if line.strip()]


def load_inputs(path: pathlib.Path = INPUT_PATH) -> tuple[dict[str, dict], dict[str, str]]:
    rows = load_jsonl(path)
    lines = [line for line in path.read_text(encoding="utf-8").splitlines() if line.strip()]
    by_id = {row["case_id"]: row for row in rows}
    line_hashes = {
        row["case_id"]: hashlib.sha256(line.encode("utf-8")).hexdigest()
        for row, line in zip(rows, lines)
    }
    return by_id, line_hashes


def schema_errors(instance: dict, schema_path: pathlib.Path, where: str) -> list[str]:
    schema = json.loads(schema_path.read_text(encoding="utf-8"))
    validator = Draft202012Validator(schema, format_checker=FormatChecker())
    errors: list[str] = []
    for error in sorted(validator.iter_errors(instance), key=lambda item: list(item.path)):
        path = "/".join(str(part) for part in error.path) or "<root>"
        errors.append(f"{where}: schema {path}: {error.message}")
    return errors


def span_order_error(span: dict | None, label: str) -> list[str]:
    if not isinstance(span, dict):
        return []
    start = span.get("start")
    end = span.get("end")
    if not isinstance(start, int) or not isinstance(end, int):
        return [f"{label}: start/end must be integers"]
    if start < 0 or end <= start:
        return [f"{label}: invalid offset order {start}..{end}"]
    return []


def span_slice(sentence: str, span: dict, coordinate_system: str, label: str) -> list[str]:
    errors = span_order_error(span, label)
    if errors or not isinstance(span, dict):
        return errors
    if not isinstance(sentence, str):
        return [f"{label}: reference text must be a string"]
    start = span["start"]
    end = span["end"]
    surface = span.get("surface")
    if not isinstance(surface, str) or not surface:
        return [f"{label}: surface must be non-empty"]
    try:
        if coordinate_system == "utf16_code_units":
            units = sentence.encode("utf-16-le")
            if end > len(units) // 2:
                return [f"{label}: end {end} outside UTF-16 length {len(units) // 2}"]
            sliced = units[start * 2:end * 2].decode("utf-16-le")
        elif coordinate_system == "utf8_bytes":
            data = sentence.encode("utf-8")
            if end > len(data):
                return [f"{label}: end {end} outside UTF-8 length {len(data)}"]
            sliced = data[start:end].decode("utf-8")
        elif coordinate_system == "alignment_matrix_indices":
            return []
        else:
            return [f"{label}: unknown coordinate system {coordinate_system!r}"]
    except UnicodeDecodeError:
        return [f"{label}: offset splits a code point"]
    if sliced != surface:
        errors.append(f"{label}: slice {sliced!r} != surface {surface!r}")
    return errors


def _as_input_span(span: dict) -> dict:
    return {
        "surface": span.get("surface"),
        "start": span.get("start"),
        "end": span.get("end"),
    }


def _as_source_span(input_span: dict) -> dict:
    return {
        "surface": input_span.get("surface"),
        "start": input_span.get("start_utf16"),
        "end": input_span.get("end_utf16"),
    }


def validate_prediction(
    record: dict,
    input_record: dict,
    gold_record: dict | None = None,
    schema_validation: bool = True,
) -> list[str]:
    where = f"prediction {record.get('case_id', '?')}"
    errors: list[str] = []
    if schema_validation:
        errors.extend(schema_errors(record, PREDICTION_SCHEMA, where))
    input_block = record.get("input") if isinstance(record.get("input"), dict) else {}
    extracted_block = record.get("extracted") if isinstance(record.get("extracted"), dict) else {}
    if record.get("case_id") != input_record.get("case_id"):
        errors.append(f"{where}: case_id does not match input")
    if input_block.get("input_mode") != input_record.get("input_mode"):
        errors.append(f"{where}: input_mode does not match input")
    if input_block.get("dataset") != "lexical-eval-dev-v2":
        errors.append(f"{where}: dataset must be lexical-eval-dev-v2")
    experiment = record.get("experiment_id")
    alignment = record.get("alignment")
    if not isinstance(alignment, dict):
        return errors + [f"{where}: alignment must be an object"]
    method = alignment.get("method")
    if EXPECTED_METHOD := EXPERIMENT_METHOD.get(experiment):
        if method != EXPECTED_METHOD:
            errors.append(
                f"{where}: experiment {experiment} requires alignment method {EXPECTED_METHOD}, got {method}"
            )
    else:
        errors.append(f"{where}: unknown experiment_id {experiment!r}")
    expected_kind = INPUT_SOURCE_KIND.get(input_record.get("input_mode"))
    if alignment.get("source_kind") != expected_kind:
        errors.append(
            f"{where}: input_mode {input_record.get('input_mode')} requires source_kind {expected_kind}, "
            f"got {alignment.get('source_kind')}"
        )
    sentence = input_record.get("sentence", "")
    source = alignment.get("source_span")
    expected_source = (
        _as_source_span(input_record.get("tap", {}))
        if input_record.get("input_mode") == "tap_only"
        else _as_source_span(input_record.get("given_span") or {})
    )
    if not isinstance(source, dict):
        errors.append(f"{where}: source_span is required")
    else:
        errors.extend(span_slice(sentence, source, "utf16_code_units", f"{where}.source_span"))
        if _as_input_span(source) != expected_source:
            errors.append(
                f"{where}: source_span {source} does not match input {expected_source}"
            )
    status = record.get("status")
    primary = extracted_block.get("primary")
    if status == "OK":
        if not isinstance(primary, dict):
            errors.append(f"{where}: status OK requires a non-null primary")
        elif not str(primary.get("translation", "")).strip():
            errors.append(f"{where}: status OK requires a non-empty primary.translation")
    if status in ("ERROR", "INVALID") and record.get("error") is None:
        errors.append(f"{where}: status {status} requires error details")
    if status not in ("ERROR", "INVALID") and record.get("error") is not None:
        errors.append(f"{where}: non-error status must not carry error details")

    mt = record.get("machine_translation")
    scoring = alignment.get("scoring") if isinstance(alignment.get("scoring"), dict) else {}
    target = alignment.get("target_en_span")
    discovered = alignment.get("discovered_mwe_span")
    target_coord = alignment.get("target_coordinate_system")
    if experiment in LEXICAL_IDS:
        if method != "not_applicable":
            errors.append(f"{where}: {experiment} must use not_applicable alignment")
        if mt is not None:
            errors.append(f"{where}: {experiment} must not claim a machine translation")
        if target is not None:
            errors.append(f"{where}: {experiment} must not fabricate an English span")
        if discovered is not None:
            errors.append(f"{where}: {experiment} must not fabricate an MWE span")
        if target_coord is not None:
            errors.append(f"{where}: {experiment} must not claim a target coordinate system")
        if alignment.get("evidence_status") != "NOT_APPLICABLE":
            errors.append(f"{where}: {experiment} evidence_status must be NOT_APPLICABLE")
        if scoring.get("target_en_alignment") != "NOT_APPLICABLE":
            errors.append(f"{where}: {experiment} target alignment must be NOT_APPLICABLE")
    elif experiment in BERGAMOT_IDS:
        if not isinstance(mt, dict):
            errors.append(f"{where}: Bergamot requires machine_translation")
        else:
            text = mt.get("text")
            if not isinstance(text, str) or not text:
                errors.append(f"{where}: machine_translation.text must be non-empty")
            elif mt.get("sha256") != sha256_text(text):
                errors.append(f"{where}: machine_translation.sha256 does not match text")
            if target_coord is None:
                errors.append(f"{where}: Bergamot requires target_coordinate_system")
            if target_coord != mt.get("coordinate_system"):
                errors.append(f"{where}: machine_translation and alignment coordinate systems differ")
            if not str(alignment.get("offset_conversion") or "").strip():
                errors.append(f"{where}: Bergamot requires offset_conversion")
            if mt.get("offset_conversion") != alignment.get("offset_conversion"):
                errors.append(f"{where}: machine_translation and alignment offset conversions differ")
            spans = mt.get("extracted_target_spans")
            if not isinstance(spans, list):
                errors.append(f"{where}: machine_translation.extracted_target_spans must be an array")
            else:
                for index, span in enumerate(spans):
                    errors.extend(
                        span_slice(text, span, target_coord or "utf16_code_units", f"{where}.mt_span[{index}]")
                    )
                if isinstance(target, dict) and not any(
                    _as_input_span(span) == _as_input_span(target) for span in spans
                ):
                    errors.append(f"{where}: target_en_span is not in extracted_target_spans")
            if experiment == "BERGAMOT-NATIVE-ALIGNMENT" and mt.get("raw_alignment") is None:
                errors.append(f"{where}: native alignment requires raw_alignment")
            if experiment == "BERGAMOT-HTML-PROJECTION" and not mt.get("html_projection"):
                errors.append(f"{where}: HTML projection requires html_projection")
            expected_evidence = "PRESENT" if isinstance(target, dict) or (isinstance(spans, list) and spans) else "MISSING"
            if alignment.get("evidence_status") != expected_evidence:
                errors.append(
                    f"{where}: evidence_status must be {expected_evidence} for the observed target spans"
                )
        if scoring.get("target_en_alignment") not in ("UNSCORED", "NOT_EVALUATED"):
            errors.append(f"{where}: Bergamot target_en_alignment must be UNSCORED/NOT_EVALUATED")
        if target_coord is not None and isinstance(target, dict):
            errors.extend(span_slice(mt.get("text", ""), target, target_coord, f"{where}.target_en_span"))
    else:
        errors.append(f"{where}: unknown experiment_id {experiment!r}")

    if discovered is not None:
        if input_record.get("input_mode") != "tap_only":
            errors.append(f"{where}: discovered_mwe_span is only valid for tap_only")
        if isinstance(discovered, dict):
            errors.extend(span_slice(sentence, discovered, "utf16_code_units", f"{where}.discovered_mwe_span"))
    if isinstance(target, dict) and not isinstance(mt, dict):
        errors.append(f"{where}: target_en_span requires machine_translation")

    if isinstance(primary, dict):
        if primary.get("source_mwe_span") != discovered:
            errors.append(f"{where}: primary.source_mwe_span must equal alignment.discovered_mwe_span")
        if primary.get("target_en_span") != target:
            errors.append(f"{where}: primary.target_en_span must equal alignment.target_en_span")
        if experiment in LEXICAL_IDS:
            if primary.get("source_mwe_span") is not None or primary.get("target_en_span") is not None:
                errors.append(f"{where}: lexical baseline must not carry MWE/English spans")

    if scoring.get("target_en_alignment") in ("NOT_EVALUATED", "NOT_APPLICABLE"):
        if not str(scoring.get("na_reason") or "").strip():
            errors.append(f"{where}: na_reason is required for NOT_EVALUATED/NOT_APPLICABLE")
    if method == "not_applicable" and not str(scoring.get("na_reason") or "").strip():
        errors.append(f"{where}: na_reason is required for not_applicable alignment")
    if gold_record is not None:
        gold_kind = gold_record.get("evaluation_span_kind")
        expected_mwe = {
            "single_word": "NOT_APPLICABLE_SINGLE_WORD",
            "mwe": "NOT_APPLICABLE_GIVEN" if input_record.get("input_mode") == "given_span" else "UNSCORED",
        }.get(gold_kind)
        if expected_mwe and scoring.get("mwe_discovery") != expected_mwe:
            errors.append(
                f"{where}: mwe_discovery must be {expected_mwe} for {gold_kind}/{input_record.get('input_mode')}"
            )
        expected_target = (
            "NOT_APPLICABLE" if experiment in LEXICAL_IDS else "NOT_EVALUATED"
        )
        if scoring.get("target_en_alignment") != expected_target:
            errors.append(
                f"{where}: current v2 gold has no English span; target_en_alignment must be {expected_target}"
            )
        gold_alignment = gold_record.get("alignment") if isinstance(gold_record.get("alignment"), dict) else {}
        if gold_alignment.get("target_en_status") != "NOT_ANNOTATED":
            errors.append(f"{where}: expected NOT_ANNOTATED English gold for the current dataset")
    return errors


def validate_scoring(record: dict, schema_validation: bool = True) -> list[str]:
    where = f"scoring {record.get('case_id', '?')}"
    errors = schema_errors(record, SCORING_SCHEMA, where) if schema_validation else []
    for key in ("mwe_discovery", "target_en_alignment", "source_consistency"):
        block = record.get(key)
        if isinstance(block, dict):
            errors.extend(span_order_error(block.get("gold_span"), f"{where}.{key}.gold_span"))
            errors.extend(span_order_error(block.get("predicted_span"), f"{where}.{key}.predicted_span"))
    return errors


def validate_prediction_file(
    prediction_path: pathlib.Path,
    input_path: pathlib.Path = INPUT_PATH,
    gold_path: pathlib.Path = GOLD_PATH,
    schema_validation: bool = True,
) -> list[str]:
    inputs, line_hashes = load_inputs(input_path)
    gold = {row["case_id"]: row for row in load_jsonl(gold_path)}
    errors: list[str] = []
    expected_input_sha = hashlib.sha256(input_path.read_bytes()).hexdigest()
    if expected_input_sha != EXPECTED_INPUT_SHA:
        errors.append(f"input SHA-256 changed: {expected_input_sha} != {EXPECTED_INPUT_SHA}")
    seen: set[str] = set()
    rows = load_jsonl(prediction_path)
    for line, record in enumerate(rows, 1):
        case_id = record.get("case_id")
        if case_id in seen:
            errors.append(f"prediction line {line}: duplicate case_id {case_id}")
        seen.add(case_id)
        if case_id not in inputs:
            errors.append(f"prediction line {line}: unknown case_id {case_id}")
            continue
        input_block = record.get("input") if isinstance(record.get("input"), dict) else {}
        if input_block.get("input_sha256") != expected_input_sha:
            errors.append(f"prediction line {line}: input_sha256 mismatch")
        if input_block.get("case_sha256") != line_hashes.get(case_id):
            errors.append(f"prediction line {line}: case_sha256 mismatch")
        errors.extend(validate_prediction(record, inputs[case_id], gold.get(case_id), schema_validation))
    if seen != set(inputs):
        errors.append(f"prediction case set mismatch; missing={sorted(set(inputs) - seen)[:5]}")
    return errors


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("predictions", type=pathlib.Path)
    parser.add_argument("--input", type=pathlib.Path, default=INPUT_PATH)
    parser.add_argument("--gold", type=pathlib.Path, default=GOLD_PATH)
    args = parser.parse_args()
    errors = validate_prediction_file(args.predictions, args.input, args.gold)
    if errors:
        print("INVALID")
        for error in errors[:100]:
            print(" -", error)
        if len(errors) > 100:
            print(f" ... {len(errors) - 100} more")
        return 1
    print("OK")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
