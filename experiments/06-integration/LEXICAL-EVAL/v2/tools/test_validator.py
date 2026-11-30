#!/usr/bin/env python3
"""Positive and negative tests for the v2 lexical-eval validator."""
from __future__ import annotations

import json
import pathlib
import shutil
import sys
import tempfile
import unittest

from jsonschema import Draft202012Validator, FormatChecker

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import validate_dev_set as validator  # noqa: E402

ROOT = pathlib.Path(__file__).resolve().parent.parent


def load_jsonl(path: pathlib.Path) -> list[dict]:
    return [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines() if line.strip()]


def write_jsonl(path: pathlib.Path, rows: list[dict]) -> None:
    path.write_text("".join(json.dumps(row, ensure_ascii=False) + "\n" for row in rows), encoding="utf-8")


class ValidatorTests(unittest.TestCase):
    def setUp(self) -> None:
        self.temp = tempfile.TemporaryDirectory()
        self.base = pathlib.Path(self.temp.name) / "v2"
        shutil.copytree(ROOT, self.base)

    def tearDown(self) -> None:
        self.temp.cleanup()

    def validate(self) -> list[str]:
        errors, _ = validator.validate_dataset(base=self.base)
        return errors

    def test_positive_dataset(self) -> None:
        self.assertEqual(self.validate(), [])

    def test_wrong_counts(self) -> None:
        input_path = self.base / "dev-input.jsonl"
        gold_path = self.base / "dev-gold-draft.jsonl"
        write_jsonl(input_path, load_jsonl(input_path)[:-1])
        write_jsonl(gold_path, load_jsonl(gold_path)[:-1])
        errors = self.validate()
        self.assertTrue(any("119 cases" in error for error in errors), errors)

    def test_missing_required_field(self) -> None:
        input_path = self.base / "dev-input.jsonl"
        rows = load_jsonl(input_path)
        del rows[0]["tap"]
        write_jsonl(input_path, rows)
        errors = self.validate()
        self.assertTrue(any("schema" in error and "tap" in error for error in errors), errors)

    def test_invalid_offset(self) -> None:
        input_path = self.base / "dev-input.jsonl"
        rows = load_jsonl(input_path)
        rows[0]["tap"]["end_utf16"] += 1000
        write_jsonl(input_path, rows)
        errors = self.validate()
        self.assertTrue(any("outside" in error or "slice" in error for error in errors), errors)

    def test_duplicate_case_id(self) -> None:
        input_path = self.base / "dev-input.jsonl"
        gold_path = self.base / "dev-gold-draft.jsonl"
        inputs = load_jsonl(input_path)
        gold = load_jsonl(gold_path)
        inputs[1]["case_id"] = inputs[0]["case_id"]
        gold[1]["case_id"] = gold[0]["case_id"]
        write_jsonl(input_path, inputs)
        write_jsonl(gold_path, gold)
        errors = self.validate()
        self.assertTrue(any("duplicate case_id" in error for error in errors), errors)

    def test_extra_input_field_schema_violation(self) -> None:
        input_path = self.base / "dev-input.jsonl"
        rows = load_jsonl(input_path)
        rows[0]["target"] = "leak"
        write_jsonl(input_path, rows)
        errors = self.validate()
        self.assertTrue(any("additional properties" in error.lower() for error in errors), errors)

    def test_mwe_boundary_mismatch(self) -> None:
        gold_path = self.base / "dev-gold-draft.jsonl"
        rows = load_jsonl(gold_path)
        mwe = next(row for row in rows if row["case_id"] == "LEF-0004")
        mwe["alignment"]["mwe_span"]["end_utf16"] -= 1
        write_jsonl(gold_path, rows)
        errors = self.validate()
        self.assertTrue(any("slice" in error or "surface" in error for error in errors), errors)

    def test_manifest_distribution_mismatch(self) -> None:
        manifest_path = self.base / "dev-input.manifest.json"
        manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
        manifest["distribution"]["tap_only"] += 1
        manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        errors = self.validate()
        self.assertTrue(any("manifest distribution mismatch" in error for error in errors), errors)

    def test_tap_only_with_given_span(self) -> None:
        input_path = self.base / "dev-input.jsonl"
        rows = load_jsonl(input_path)
        row = next(item for item in rows if item["input_mode"] == "tap_only")
        row["given_span"] = dict(row["tap"])
        write_jsonl(input_path, rows)
        errors = self.validate()
        self.assertTrue(any("tap_only must not carry given_span" in error for error in errors), errors)


    def test_given_span_missing(self) -> None:
        input_path = self.base / "dev-input.jsonl"
        rows = load_jsonl(input_path)
        row = next(item for item in rows if item["input_mode"] == "given_span")
        row["given_span"] = None
        write_jsonl(input_path, rows)
        errors = self.validate()
        self.assertTrue(any("given_span mode requires given_span" in error for error in errors), errors)

    def test_gold_extra_field_schema_violation(self) -> None:
        gold_path = self.base / "dev-gold-draft.jsonl"
        rows = load_jsonl(gold_path)
        rows[0]["target"] = "leak"
        write_jsonl(gold_path, rows)
        errors = self.validate()
        self.assertTrue(any("additional properties" in error.lower() for error in errors), errors)

    def test_mwe_discovery_mode_mismatch(self) -> None:
        gold_path = self.base / "dev-gold-draft.jsonl"
        rows = load_jsonl(gold_path)
        row = next(item for item in rows if item["case_id"] == "LEF-0004")
        row["alignment"]["mwe_discovery"] = "GIVEN"
        write_jsonl(gold_path, rows)
        errors = self.validate()
        self.assertTrue(any("must require discovery" in error for error in errors), errors)

    def test_predictions_schema_valid_and_invalid_experiment_id(self) -> None:
        schema = json.loads((self.base / "schemas/predictions.schema.json").read_text(encoding="utf-8"))
        validator_instance = Draft202012Validator(schema, format_checker=FormatChecker())
        record = {
            "schema_version": "lexical-eval-prediction-v2",
            "case_id": "LEF-0001",
            "experiment_id": "DICT-XS-DESKTOP-01",
            "engine": {
                "name": "dict-xs",
                "revision": "test",
                "runtime": "test",
                "model_sha256": "0" * 64,
                "config_sha256": "1" * 64,
            },
            "input": {
                "dataset": "lexical-eval-dev-v2",
                "input_mode": "tap_only",
                "input_sha256": "2" * 64,
                "case_sha256": "3" * 64,
                "model_input_sha256": "4" * 64,
            },
            "raw_output": None,
            "extracted": {"primary": None, "alternatives": []},
            "status": "ABSTAIN",
            "error": None,
            "latency_ms": 0,
            "memory": {"peak_rss_kb": 0},
            "alignment": {
                "method": "not_applicable",
                "source_kind": "tap",
                "source_span": {"start_utf16": 0, "end_utf16": 4},
                "discovered_mwe_span": None,
                "target_en_span": None,
                "status": "NOT_APPLICABLE",
                "source_status": "MATCHES_INPUT",
                "mwe_discovery_status": "NOT_APPLICABLE_SINGLE_WORD",
                "target_en_status": "NOT_APPLICABLE",
                "na_reason": "dict-xs has no sentence-level alignment",
            },
        }
        self.assertEqual(list(validator_instance.iter_errors(record)), [])
        record["experiment_id"] = "BERGAMOT-DESKTOP-01"
        self.assertTrue(list(validator_instance.iter_errors(record)))


if __name__ == "__main__":
    unittest.main()
