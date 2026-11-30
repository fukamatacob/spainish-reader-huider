#!/usr/bin/env python3
"""Validate the frozen lexical-evaluation development set v2 (R2 validator v3).

The validator deliberately targets this dataset, not a universal evaluation
framework. It checks the published JSON Schemas, UTF-16 spans, mode separation,
gold/input separation, the v2 distribution contract and all freeze hashes.

Usage:
  python3 tools/validate_dev_set.py
  python3 tools/validate_dev_set.py --selftest
  python3 -m unittest discover -s tools -p 'test_*.py'
"""
from __future__ import annotations

import argparse
import hashlib
import json
import pathlib
import sys
import unicodedata
from collections import Counter

try:
    from jsonschema import Draft202012Validator, FormatChecker
except ImportError as error:  # pragma: no cover - exercised by CLI
    raise SystemExit(
        "jsonschema is required for schema validation; install requirements-dev.txt"
    ) from error

ROOT = pathlib.Path(__file__).resolve().parent.parent
INPUT_SCHEMA = ROOT / "schemas/dev-input.schema.json"
GOLD_SCHEMA = ROOT / "schemas/dev-gold-draft.schema.json"
PREDICTIONS_SCHEMA = ROOT / "schemas/predictions.schema.json"
EXPECTED_INPUT_VERSION = "lexical-eval-dev-input-v2"
EXPECTED_GOLD_VERSION = "lexical-eval-dev-gold-draft-v2"
EXPECTED_PREDICTION_VERSION = "lexical-eval-prediction-v2"
DATASET = "lexical-eval-dev-v2"
EXPECTED_CASES = 120
EXPECTED_IDS = {f"LEF-{number:04d}" for number in range(1, EXPECTED_CASES + 1)}
# Contract for v2, not read from the manifest. The manifest is generated from
# the records and must agree with these values.
EXPECTED_DISTRIBUTION = {
    "cases": 120,
    "single_word": 109,
    "mwe": 11,
    "tap_only": 115,
    "given_span": 5,
    "tap_only_single_word": 109,
    "tap_only_mwe": 6,
    "given_span_mwe": 5,
}
GOLD_FIELDS = {
    "translation_acceptable",
    "evaluation_target",
    "evaluation_span_kind",
    "alignment",
    "mwe_span",
}


def sha256(path: pathlib.Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load_jsonl(path: pathlib.Path) -> list[dict]:
    rows: list[dict] = []
    for line_number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
        if not line.strip():
            continue
        try:
            row = json.loads(line)
        except json.JSONDecodeError as error:
            raise SystemExit(f"{path}:{line_number}: invalid JSON: {error}") from error
        if not isinstance(row, dict):
            raise SystemExit(f"{path}:{line_number}: record must be an object")
        rows.append(row)
    return rows


def well_formed_utf16(value: str) -> bool:
    index = 0
    while index < len(value):
        code = ord(value[index])
        if 0xD800 <= code <= 0xDBFF:
            if index + 1 >= len(value):
                return False
            if not 0xDC00 <= ord(value[index + 1]) <= 0xDFFF:
                return False
            index += 2
            continue
        if 0xDC00 <= code <= 0xDFFF:
            return False
        index += 1
    return True


def utf16_units(value: str) -> bytes:
    return value.encode("utf-16-le", "surrogatepass")


def check_span(sentence: str, span: dict, label: str) -> list[str]:
    errors: list[str] = []
    if not well_formed_utf16(sentence):
        return [f"{label}: sentence is not well-formed UTF-16"]
    surface = span.get("surface")
    start = span.get("start_utf16")
    end = span.get("end_utf16")
    if not isinstance(surface, str) or not surface:
        return [f"{label}: surface must be a non-empty string"]
    if not isinstance(start, int) or not isinstance(end, int):
        return [f"{label}: offsets must be integers"]
    units = utf16_units(sentence)
    unit_count = len(units) // 2
    if start < 0 or end > unit_count or end <= start:
        errors.append(f"{label}: span {start}..{end} outside 0..{unit_count}")
        return errors
    try:
        sliced = units[start * 2:end * 2].decode("utf-16-le")
    except UnicodeDecodeError:
        errors.append(f"{label}: span splits a UTF-16 surrogate pair")
        return errors
    if sliced != surface:
        errors.append(f"{label}: slice {sliced!r} != surface {surface!r}")
    if unicodedata.combining(surface[0]):
        errors.append(f"{label}: surface starts with a combining mark")
    if surface != surface.strip() or "\x00" in surface or "\n" in surface:
        errors.append(f"{label}: surface has edge whitespace, NUL or newline")
    return errors


def json_schema_errors(instance: dict, schema_path: pathlib.Path, where: str) -> list[str]:
    schema = json.loads(schema_path.read_text(encoding="utf-8"))
    validator = Draft202012Validator(schema, format_checker=FormatChecker())
    errors: list[str] = []
    for error in sorted(validator.iter_errors(instance), key=lambda item: list(item.path)):
        path = "/".join(str(part) for part in error.path) or "<root>"
        errors.append(f"{where}: schema {path}: {error.message}")
    return errors


def validate_input_record(record: dict, line: int) -> list[str]:
    where = f"input line {line} ({record.get('case_id', '?')})"
    errors = json_schema_errors(record, INPUT_SCHEMA, where)
    if set(record) & GOLD_FIELDS:
        errors.append(f"{where}: gold fields are not allowed in input")
    sentence = record.get("sentence")
    tap = record.get("tap")
    if isinstance(sentence, str) and isinstance(tap, dict):
        errors.extend(check_span(sentence, tap, f"{where}.tap"))
        if any(character.isspace() for character in str(tap.get("surface", ""))):
            errors.append(f"{where}.tap: tap surface must be one token")
    given = record.get("given_span")
    if isinstance(sentence, str) and isinstance(given, dict):
        errors.extend(check_span(sentence, given, f"{where}.given_span"))
        if isinstance(tap, dict):
            if not (
                given.get("start_utf16", 0) <= tap.get("start_utf16", -1)
                and tap.get("end_utf16", -1) <= given.get("end_utf16", 0)
            ):
                errors.append(f"{where}: tap must lie inside given_span")
            if given.get("surface") == tap.get("surface"):
                errors.append(f"{where}: given_span must be wider than tap")
    if record.get("input_mode") == "tap_only" and given is not None:
        errors.append(f"{where}: tap_only must not carry given_span")
    if record.get("input_mode") == "given_span" and not isinstance(given, dict):
        errors.append(f"{where}: given_span mode requires given_span")
    return errors


def validate_gold_record(
    record: dict, input_record: dict, line: int
) -> list[str]:
    where = f"gold line {line} ({record.get('case_id', '?')})"
    errors = json_schema_errors(record, GOLD_SCHEMA, where)
    sentence = input_record.get("sentence")
    mode = input_record.get("input_mode")
    if not isinstance(sentence, str):
        return errors
    alignment = record.get("alignment")
    if not isinstance(alignment, dict):
        return errors + [f"{where}: alignment must be an object"]
    source = alignment.get("source_span")
    mwe = alignment.get("mwe_span")
    target = record.get("evaluation_target")
    kind = record.get("evaluation_span_kind")
    if isinstance(source, dict):
        errors.extend(check_span(sentence, source, f"{where}.alignment.source_span"))
    if isinstance(mwe, dict):
        errors.extend(check_span(sentence, mwe, f"{where}.alignment.mwe_span"))
    if mode == "given_span" and kind != "mwe":
        errors.append(f"{where}: given_span mode is only valid for an MWE")
    if kind == "single_word":
        if mwe is not None:
            errors.append(f"{where}: single-word case must not have mwe_span")
        if target != (source or {}).get("surface"):
            errors.append(f"{where}: evaluation_target must equal source_span.surface")
        if alignment.get("mwe_discovery") != "NOT_APPLICABLE":
            errors.append(f"{where}: single-word mwe_discovery must be NOT_APPLICABLE")
        if "mwe" in record.get("checks", []):
            errors.append(f"{where}: single-word case must not include the mwe check")
    elif kind == "mwe":
        if not isinstance(mwe, dict):
            errors.append(f"{where}: MWE case requires mwe_span")
        elif target != mwe.get("surface"):
            errors.append(f"{where}: evaluation_target must equal mwe_span.surface")
        if isinstance(mwe, dict) and not any(ch.isspace() for ch in str(mwe.get("surface", ""))):
            errors.append(f"{where}: MWE span must contain whitespace")
        if "mwe" not in record.get("checks", []):
            errors.append(f"{where}: MWE case must include the mwe check")
        if "mwe" not in record.get("categories", []):
            errors.append(f"{where}: MWE case must include the mwe category")
        if mode == "tap_only":
            if alignment.get("source_kind") != "tap":
                errors.append(f"{where}: tap_only MWE source_kind must be tap")
            if alignment.get("mwe_discovery") != "REQUIRED":
                errors.append(f"{where}: tap_only MWE must require discovery")
            if not isinstance(mwe, dict) or not isinstance(source, dict):
                errors.append(f"{where}: tap_only MWE needs tap and gold MWE spans")
            elif not (
                mwe.get("start_utf16", 0) <= source.get("start_utf16", -1)
                and source.get("end_utf16", -1) <= mwe.get("end_utf16", 0)
            ):
                errors.append(f"{where}: tap must lie inside gold MWE span")
            if isinstance(source, dict) and source.get("surface") == target:
                errors.append(f"{where}: tap surface must not equal the full MWE")
        elif mode == "given_span":
            if alignment.get("source_kind") != "given_span":
                errors.append(f"{where}: given_span MWE source_kind must be given_span")
            if alignment.get("mwe_discovery") != "GIVEN":
                errors.append(f"{where}: given_span MWE discovery must be GIVEN")
            if source != mwe:
                errors.append(f"{where}: given_span source must equal mwe_span")
        else:
            errors.append(f"{where}: unknown input mode {mode!r}")
    else:
        errors.append(f"{where}: unknown evaluation_span_kind {kind!r}")
    # Source span must match the exact input projection.
    expected_source = input_record.get("tap") if mode == "tap_only" else input_record.get("given_span")
    if source != expected_source:
        errors.append(f"{where}: source_span must equal the input {mode} span")
    if alignment.get("target_en_status") == "NOT_ANNOTATED" and alignment.get("target_en_span") is not None:
        errors.append(f"{where}: NOT_ANNOTATED target_en_span must be null")
    if alignment.get("target_en_status") == "ANNOTATED" and alignment.get("target_en_span") is None:
        errors.append(f"{where}: ANNOTATED target_en_span must be present")
    if record.get("review_status") != "UNREVIEWED":
        errors.append(f"{where}: gold must be UNREVIEWED")
    if alignment.get("review_status") != "UNREVIEWED":
        errors.append(f"{where}: alignment must be UNREVIEWED")
    return errors


def distribution(rows: list[dict], gold_rows: list[dict]) -> dict[str, int]:
    kind_by_id = {row["case_id"]: row["evaluation_span_kind"] for row in gold_rows}
    counts = Counter()
    counts["cases"] = len(rows)
    for row in rows:
        mode = row["input_mode"]
        kind = kind_by_id.get(row["case_id"])
        if kind is None:
            continue
        counts[mode] += 1
        counts[kind] += 1
        if mode == "tap_only" and kind == "single_word":
            counts["tap_only_single_word"] += 1
        if mode == "tap_only" and kind == "mwe":
            counts["tap_only_mwe"] += 1
        if mode == "given_span" and kind == "mwe":
            counts["given_span_mwe"] += 1
    return {key: counts.get(key, 0) for key in EXPECTED_DISTRIBUTION}


def validate_manifest(base: pathlib.Path, manifest: dict, input_path: pathlib.Path, gold_path: pathlib.Path) -> list[str]:
    errors: list[str] = []
    expected_hashes = {
        "input_sha256": input_path,
        "gold_sha256": gold_path,
        "input_schema_sha256": base / "schemas/dev-input.schema.json",
        "gold_schema_sha256": base / "schemas/dev-gold-draft.schema.json",
        "predictions_schema_sha256": base / "schemas/predictions.schema.json",
        "provenance_sha256": base / "provenance.json",
        "validator_sha256": base / "tools/validate_dev_set.py",
        "validator_tests_sha256": base / "tools/test_validator.py",
    }
    if manifest.get("schema_version") != "lexical-eval-freeze-v2":
        errors.append("manifest schema_version mismatch")
    if manifest.get("dataset") != DATASET:
        errors.append("manifest dataset mismatch")
    if manifest.get("gold_status") != "UNREVIEWED":
        errors.append("manifest gold_status must be UNREVIEWED")
    if manifest.get("supersedes") != "lexical-eval-dev-v1":
        errors.append("manifest supersedes must name lexical-eval-dev-v1")
    for key, path in expected_hashes.items():
        if key not in manifest:
            errors.append(f"manifest missing {key}")
        elif manifest[key] != sha256(path):
            errors.append(f"manifest {key} mismatch")
    return errors


def validate_dataset(
    input_path: pathlib.Path | None = None,
    gold_path: pathlib.Path | None = None,
    manifest_path: pathlib.Path | None = None,
    base: pathlib.Path | None = None,
    schema_validation: bool = True,
) -> tuple[list[str], dict[str, int]]:
    base = base or ROOT
    input_path = input_path or base / "dev-input.jsonl"
    gold_path = gold_path or base / "dev-gold-draft.jsonl"
    manifest_path = manifest_path or base / "dev-input.manifest.json"
    input_rows = load_jsonl(input_path)
    gold_rows = load_jsonl(gold_path)
    errors: list[str] = []
    if len(input_rows) != EXPECTED_CASES:
        errors.append(f"input has {len(input_rows)} cases, expected {EXPECTED_CASES}")
    if len(gold_rows) != EXPECTED_CASES:
        errors.append(f"gold has {len(gold_rows)} cases, expected {EXPECTED_CASES}")
    ids: set[str] = set()
    input_by_id: dict[str, dict] = {}
    for line, record in enumerate(input_rows, 1):
        if schema_validation:
            errors.extend(validate_input_record(record, line))
        case_id = record.get("case_id")
        if case_id in ids:
            errors.append(f"input line {line}: duplicate case_id {case_id}")
        ids.add(case_id)
        input_by_id[case_id] = record
    if ids != EXPECTED_IDS:
        errors.append(
            f"case_id set mismatch; missing={sorted(EXPECTED_IDS - ids)[:5]} "
            f"unexpected={sorted(ids - EXPECTED_IDS)[:5]}"
        )
    gold_by_id: dict[str, dict] = {}
    for line, record in enumerate(gold_rows, 1):
        case_id = record.get("case_id")
        if case_id in gold_by_id:
            errors.append(f"gold line {line}: duplicate case_id {case_id}")
        gold_by_id[case_id] = record
    if set(gold_by_id) != ids:
        errors.append("gold case_ids do not match input case_ids")
    for line, record in enumerate(gold_rows, 1):
        case_id = record.get("case_id")
        input_record = input_by_id.get(case_id)
        if input_record is not None:
            if schema_validation:
                errors.extend(validate_gold_record(record, input_record, line))
    actual = distribution(input_rows, gold_rows)
    if actual != EXPECTED_DISTRIBUTION:
        errors.append(f"distribution mismatch: actual={actual} expected={EXPECTED_DISTRIBUTION}")
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    if manifest.get("distribution") != actual:
        errors.append(f"manifest distribution mismatch: {manifest.get('distribution')} != {actual}")
    if manifest.get("case_count") != actual["cases"]:
        errors.append("manifest case_count mismatch")
    errors.extend(validate_manifest(base, manifest, input_path, gold_path))
    return errors, actual


def selftest() -> list[str]:
    errors: list[str] = []
    cases = [
        ("café", {"surface": "café", "start_utf16": 0, "end_utf16": 4}, True),
        ("El nin\u0303o", {"surface": "nin\u0303o", "start_utf16": 3, "end_utf16": 8}, True),
        ("Hola 🙂 mundo", {"surface": "🙂", "start_utf16": 5, "end_utf16": 7}, True),
        ("Hola 🙂 mundo", {"surface": "🙂", "start_utf16": 5, "end_utf16": 6}, False),
        ("Hola 🙂 mundo", {"surface": "🙂", "start_utf16": 6, "end_utf16": 7}, False),
        ("café", {"surface": "cafe", "start_utf16": 0, "end_utf16": 4}, False),
    ]
    for sentence, span, expected_ok in cases:
        result = check_span(sentence, span, "selftest")
        if (not result) != expected_ok:
            errors.append(f"selftest failed for {sentence!r}/{span!r}: {result}")
    if not well_formed_utf16("\ud83d\ude42"):
        errors.append("selftest failed: explicit surrogate pair rejected")
    if well_formed_utf16("\ud83d"):
        errors.append("selftest failed: lone high surrogate accepted")
    if well_formed_utf16("\ude42"):
        errors.append("selftest failed: lone low surrogate accepted")
    return errors


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", type=pathlib.Path)
    parser.add_argument("--gold", type=pathlib.Path)
    parser.add_argument("--manifest", type=pathlib.Path)
    parser.add_argument("--base", type=pathlib.Path, default=ROOT)
    parser.add_argument("--selftest", action="store_true")
    args = parser.parse_args()
    errors: list[str] = []
    if args.selftest:
        errors.extend(selftest())
    try:
        dataset_errors, actual = validate_dataset(
            args.input, args.gold, args.manifest, args.base
        )
    except SystemExit as error:
        print(f"INVALID: {error}")
        return 1
    errors.extend(dataset_errors)
    if errors:
        print("INVALID")
        for error in errors[:100]:
            print(" -", error)
        if len(errors) > 100:
            print(f" ... {len(errors) - 100} more")
        return 1
    print("OK")
    print(f"distribution={actual}")
    for key in ("dev-input.jsonl", "dev-gold-draft.jsonl", "dev-input.manifest.json"):
        print(f"{key}_sha256={sha256(args.base / key)}")
    if args.selftest:
        print("offset_selftest=PASS")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
