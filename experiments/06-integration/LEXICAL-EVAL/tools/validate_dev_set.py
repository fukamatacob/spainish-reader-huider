#!/usr/bin/env python3
"""Minimal validator for the frozen lexical-evaluation development set.

This is deliberately specific to LEXICAL-EVAL-FREEZE-01. It checks UTF-16
offsets, target slices, source metadata, input/gold separation and the freeze
manifest. It is not a universal evaluation framework.

Usage:
  python3 tools/validate_dev_set.py
  python3 tools/validate_dev_set.py --input ../dev-input.jsonl \
    --gold ../dev-gold-draft.jsonl --manifest ../dev-input.manifest.json
"""
from __future__ import annotations

import argparse
import hashlib
import json
import pathlib
import sys
import unicodedata

EXPECTED_CASES = 120
EXPECTED_SINGLE = 110
EXPECTED_MWE = 10
EXPECTED_IDS = {f"LEF-{number:04d}" for number in range(1, EXPECTED_CASES + 1)}
INPUT_SCHEMA = "lexical-eval-dev-input-v1"
GOLD_SCHEMA = "lexical-eval-dev-gold-draft-v1"
DATASET = "lexical-eval-dev-v1"
GOLD_FIELDS = {
    "expected_lemma",
    "expected_pos",
    "expected_context_en",
    "expected_lemma_en",
    "acceptable_en",
    "expected_outcome",
    "english_review_status",
    "translation_acceptable",
    "alignment",
    "mwe",
}


def sha256(path: pathlib.Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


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


def check_span(sentence: str, target: str, start: int, end: int) -> list[str]:
    errors: list[str] = []
    if not well_formed_utf16(sentence):
        return ["sentence is not well-formed UTF-16"]
    units = utf16_units(sentence)
    unit_count = len(units) // 2
    if start < 0 or end > unit_count or end <= start:
        errors.append(f"span {start}..{end} outside 0..{unit_count}")
        return errors
    try:
        sliced = units[start * 2:end * 2].decode("utf-16-le")
    except UnicodeDecodeError:
        errors.append("span splits a UTF-16 surrogate pair")
        return errors
    if sliced != target:
        errors.append(f"target mismatch: {sliced!r} != {target!r}")
    if target.startswith("\ufeff"):
        errors.append("target starts with BOM")
    if target and unicodedata.combining(target[0]):
        errors.append("target starts with a combining mark")
    if target != target.strip() or "\x00" in target or "\n" in target:
        errors.append("target contains whitespace edge, NUL or newline")
    return errors


def validate_case(record: dict, line: int) -> list[str]:
    prefix = f"line {line}: "
    errors: list[str] = []
    required = {
        "schema_version",
        "case_id",
        "dataset",
        "language",
        "sentence",
        "target",
        "token_start_utf16",
        "token_end_utf16",
        "span_kind",
        "categories",
        "checks",
        "sentence_ref",
        "source",
    }
    missing = required - set(record)
    if missing:
        return [prefix + f"missing fields {sorted(missing)}"]
    if set(record) & GOLD_FIELDS:
        errors.append(prefix + "gold fields are not allowed in input")
    if record["schema_version"] != INPUT_SCHEMA:
        errors.append(prefix + "wrong schema_version")
    if record["dataset"] != DATASET:
        errors.append(prefix + "wrong dataset")
    if record["language"] != "es":
        errors.append(prefix + "language must be es")
    sentence = record["sentence"]
    target = record["target"]
    start = record["token_start_utf16"]
    end = record["token_end_utf16"]
    if not isinstance(sentence, str) or not sentence:
        errors.append(prefix + "sentence must be a non-empty string")
        return errors
    if not isinstance(target, str) or not target:
        errors.append(prefix + "target must be a non-empty string")
        return errors
    if not isinstance(start, int) or not isinstance(end, int):
        errors.append(prefix + "offsets must be integers")
        return errors
    errors.extend(prefix + e for e in check_span(sentence, target, start, end))
    kind = record["span_kind"]
    if kind not in ("single_word", "mwe"):
        errors.append(prefix + "invalid span_kind")
    elif kind == "single_word" and any(ch.isspace() for ch in target):
        errors.append(prefix + "single_word target contains whitespace")
    elif kind == "mwe" and not any(ch.isspace() for ch in target):
        errors.append(prefix + "mwe target has no whitespace")
    categories = record["categories"]
    if not isinstance(categories, list) or not categories:
        errors.append(prefix + "categories must be a non-empty array")
    checks = record["checks"]
    if not isinstance(checks, list) or "translation" not in checks or "alignment" not in checks:
        errors.append(prefix + "checks must include translation and alignment")
    if kind == "mwe" and "mwe" not in checks:
        errors.append(prefix + "mwe case must include the mwe check")
    source = record["source"]
    if not isinstance(source, dict):
        errors.append(prefix + "source must be an object")
    else:
        for key in ("source_id", "chapter", "chapter_title", "url", "revision_id", "license", "license_url"):
            if key not in source or source[key] in (None, ""):
                errors.append(prefix + f"source.{key} is required")
        if not str(source.get("url", "")).startswith("https://es.wikisource.org/wiki/"):
            errors.append(prefix + "source.url is not the expected Wikisource URL")
        if not str(source.get("license_url", "")).startswith("https://creativecommons.org/"):
            errors.append(prefix + "source.license_url is not the expected CC URL")
    return errors


def load_jsonl(path: pathlib.Path) -> list[dict]:
    rows: list[dict] = []
    for line_number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
        if not line.strip():
            continue
        try:
            rows.append(json.loads(line))
        except json.JSONDecodeError as error:
            raise SystemExit(f"{path}:{line_number}: invalid JSON: {error}") from error
    return rows


def validate_manifest(base: pathlib.Path, manifest: dict, input_path: pathlib.Path, gold_path: pathlib.Path) -> list[str]:
    errors: list[str] = []
    expected = {
        "input_sha256": input_path,
        "gold_sha256": gold_path,
        "input_schema_sha256": base / "schemas/dev-input.schema.json",
        "gold_schema_sha256": base / "schemas/dev-gold-draft.schema.json",
        "predictions_schema_sha256": base / "schemas/predictions.schema.json",
        "provenance_sha256": base / "provenance.json",
        "validator_sha256": base / "tools/validate_dev_set.py",
    }
    if manifest.get("dataset") != DATASET:
        errors.append("manifest dataset mismatch")
    if manifest.get("case_count") != EXPECTED_CASES:
        errors.append("manifest case_count mismatch")
    if manifest.get("single_word_count") != EXPECTED_SINGLE:
        errors.append("manifest single_word_count mismatch")
    if manifest.get("mwe_count") != EXPECTED_MWE:
        errors.append("manifest mwe_count mismatch")
    if manifest.get("gold_status") != "UNREVIEWED":
        errors.append("manifest gold_status must be UNREVIEWED")
    for key, path in expected.items():
        if key not in manifest:
            errors.append(f"manifest missing {key}")
        elif manifest[key] != sha256(path):
            errors.append(f"manifest {key} mismatch")
    return errors


def selftest() -> list[str]:
    errors: list[str] = []
    cases = [
        ("café", "café", 0, 4, True),
        ("El nin\u0303o", "nin\u0303o", 3, 8, True),
        ("Hola 🙂 mundo", "🙂", 5, 7, True),
        ("Hola 🙂 mundo", "🙂", 5, 6, False),
        ("Hola 🙂 mundo", "🙂", 6, 7, False),
        ("café", "cafe", 0, 4, False),
        ("café", "\u0301", 0, 1, False),
    ]
    for sentence, target, start, end, expected_ok in cases:
        result = check_span(sentence, target, start, end)
        ok = not result
        if ok != expected_ok:
            errors.append(f"selftest failed for {sentence!r}/{target!r}/{start}..{end}: {result}")
    if not well_formed_utf16("\ud83d\ude42"):
        errors.append("selftest failed: explicit surrogate pair rejected")
    if well_formed_utf16("\ud83d"):
        errors.append("selftest failed: lone high surrogate accepted")
    if well_formed_utf16("\ude42"):
        errors.append("selftest failed: lone low surrogate accepted")
    return errors


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    root = pathlib.Path(__file__).resolve().parent.parent
    parser.add_argument("--input", type=pathlib.Path, default=root / "dev-input.jsonl")
    parser.add_argument("--gold", type=pathlib.Path, default=root / "dev-gold-draft.jsonl")
    parser.add_argument("--manifest", type=pathlib.Path, default=root / "dev-input.manifest.json")
    parser.add_argument("--selftest", action="store_true", help="run built-in UTF-16/emoji/combining-mark checks")
    args = parser.parse_args()
    errors: list[str] = []
    if args.selftest:
        errors.extend(selftest())
    rows = load_jsonl(args.input)
    gold_rows = load_jsonl(args.gold)
    if len(rows) != EXPECTED_CASES:
        errors.append(f"input has {len(rows)} cases, expected {EXPECTED_CASES}")
    if len(gold_rows) != EXPECTED_CASES:
        errors.append(f"gold has {len(gold_rows)} cases, expected {EXPECTED_CASES}")
    ids: set[str] = set()
    spans: dict[tuple[str, int, int], str] = {}
    for line, record in enumerate(rows, 1):
        errors.extend(validate_case(record, line))
        case_id = record.get("case_id")
        if case_id in ids:
            errors.append(f"line {line}: duplicate case_id {case_id}")
        ids.add(case_id)
        span_key = (record.get("sentence"), record.get("token_start_utf16"), record.get("token_end_utf16"))
        if span_key in spans:
            errors.append(f"line {line}: duplicate target span also used by {spans[span_key]}")
        else:
            spans[span_key] = case_id
    if ids != EXPECTED_IDS:
        missing = sorted(EXPECTED_IDS - ids)
        unexpected = sorted(ids - EXPECTED_IDS)
        errors.append(f"case_id set mismatch; missing={missing[:5]} unexpected={unexpected[:5]}")
    gold_by_id = {row.get("case_id"): row for row in gold_rows}
    if set(gold_by_id) != ids:
        errors.append("gold case_ids do not match input case_ids")
    for case_id, gold in gold_by_id.items():
        if gold.get("schema_version") != GOLD_SCHEMA:
            errors.append(f"{case_id}: wrong gold schema_version")
        if gold.get("dataset") != DATASET:
            errors.append(f"{case_id}: wrong gold dataset")
        if gold.get("review_status") != "UNREVIEWED":
            errors.append(f"{case_id}: gold must be UNREVIEWED")
        acceptable = gold.get("translation_acceptable")
        if not isinstance(acceptable, list) or not acceptable or not all(isinstance(x, str) and x for x in acceptable):
            errors.append(f"{case_id}: acceptable translations must be a non-empty string list")
        alignment = gold.get("alignment") or {}
        if alignment.get("review_status") != "UNREVIEWED":
            errors.append(f"{case_id}: alignment must be UNREVIEWED")
        input_row = next((r for r in rows if r.get("case_id") == case_id), None)
        if input_row:
            if alignment.get("expected_surface") != input_row.get("target"):
                errors.append(f"{case_id}: alignment surface differs from input target")
            if alignment.get("expected_start_utf16") != input_row.get("token_start_utf16"):
                errors.append(f"{case_id}: alignment start differs from input")
            if alignment.get("expected_end_utf16") != input_row.get("token_end_utf16"):
                errors.append(f"{case_id}: alignment end differs from input")
            if bool(gold.get("mwe")) != (input_row.get("span_kind") == "mwe"):
                errors.append(f"{case_id}: gold mwe flag differs from input span_kind")
    manifest = json.loads(args.manifest.read_text(encoding="utf-8"))
    errors.extend(validate_manifest(root, manifest, args.input, args.gold))
    if errors:
        print("INVALID")
        for error in errors[:80]:
            print(" -", error)
        if len(errors) > 80:
            print(f" ... {len(errors) - 80} more")
        return 1
    counts = {"single_word": 0, "mwe": 0}
    for row in rows:
        counts[row["span_kind"]] += 1
    print("OK")
    print(f"input={args.input} cases={len(rows)} single={counts['single_word']} mwe={counts['mwe']}")
    print(f"input_sha256={sha256(args.input)}")
    print(f"gold_sha256={sha256(args.gold)}")
    print(f"manifest_sha256={sha256(args.manifest)}")
    if args.selftest:
        print("offset_selftest=PASS")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
