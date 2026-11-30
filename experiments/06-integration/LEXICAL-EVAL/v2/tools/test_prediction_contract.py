#!/usr/bin/env python3
"""Positive and negative tests for the v3 prediction/scoring contract."""
from __future__ import annotations

import copy
import hashlib
import json
import pathlib
import sys
import unittest

from jsonschema import Draft202012Validator, FormatChecker

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import validate_predictions as contract  # noqa: E402

ROOT = pathlib.Path(__file__).resolve().parent.parent
INPUTS, LINE_HASHES = contract.load_inputs()
GOLD = {row["case_id"]: row for row in contract.load_jsonl(contract.GOLD_PATH)}
CASE = INPUTS["LEF-0001"]
GOLD_CASE = GOLD["LEF-0001"]
INPUT_SHA = "55745bd11ce77c4159ac5ec80e54ef6848baedd35bdb69965c42f31d718b3725"


def base_prediction(experiment: str = "DICT-XS-DESKTOP-01") -> dict:
    return {
        "schema_version": "lexical-eval-prediction-v3",
        "case_id": "LEF-0001",
        "experiment_id": experiment,
        "engine": {
            "name": "test",
            "revision": "1",
            "runtime": "mac",
            "model_sha256": "0" * 64,
            "config_sha256": "1" * 64,
        },
        "input": {
            "dataset": "lexical-eval-dev-v2",
            "input_mode": "tap_only",
            "input_sha256": INPUT_SHA,
            "case_sha256": LINE_HASHES["LEF-0001"],
            "model_input_sha256": "4" * 64,
        },
        "raw_output": "raw engine output",
        "machine_translation": None,
        "extracted": {
            "primary": {
                "translation": "woman",
                "source_mwe_span": None,
                "target_en_span": None,
                "score": None,
            },
            "alternatives": [],
        },
        "status": "OK",
        "error": None,
        "latency_ms": 1.0,
        "memory": {"peak_rss_kb": 1000},
        "alignment": {
            "method": "not_applicable",
            "source_kind": "tap",
            "source_span": {"surface": "mujer", "start": 89, "end": 94},
            "discovered_mwe_span": None,
            "target_en_span": None,
            "source_coordinate_system": "utf16_code_units",
            "target_coordinate_system": None,
            "offset_conversion": None,
            "evidence_status": "NOT_APPLICABLE",
            "scoring": {
                "mwe_discovery": "NOT_APPLICABLE_SINGLE_WORD",
                "target_en_alignment": "NOT_APPLICABLE",
                "na_reason": "lexical translation has no sentence-level interlingual alignment",
            },
        },
    }


def bergamot_prediction(experiment: str = "BERGAMOT-NATIVE-ALIGNMENT") -> dict:
    record = base_prediction(experiment)
    text = "A good woman."
    target = {"surface": "woman", "start": 7, "end": 12}
    record["machine_translation"] = {
        "text": text,
        "sha256": hashlib.sha256(text.encode("utf-8")).hexdigest(),
        "source_language": "es",
        "target_language": "en",
        "coordinate_system": "utf16_code_units",
        "offset_conversion": "UTF-16 code units; no conversion",
        "raw_alignment": {"matrix": [[0.9]]},
        "html_projection": "<b>woman</b>" if experiment == "BERGAMOT-HTML-PROJECTION" else None,
        "extracted_target_spans": [target],
    }
    record["extracted"]["primary"]["target_en_span"] = target
    record["alignment"].update(
        {
            "method": "bergamot_native" if experiment == "BERGAMOT-NATIVE-ALIGNMENT" else "bergamot_html_projection",
            "target_en_span": target,
            "target_coordinate_system": "utf16_code_units",
            "offset_conversion": "UTF-16 code units; no conversion",
            "evidence_status": "PRESENT",
            "scoring": {
                "mwe_discovery": "NOT_APPLICABLE_SINGLE_WORD",
                "target_en_alignment": "NOT_EVALUATED",
                "na_reason": "english_gold_not_annotated",
            },
        }
    )
    if experiment == "BERGAMOT-HTML-PROJECTION":
        record["machine_translation"]["raw_alignment"] = None
    return record


class PredictionContractTests(unittest.TestCase):
    def assert_errors(self, record: dict, needle: str, gold: bool = True) -> None:
        errors = contract.validate_prediction(record, CASE, GOLD_CASE if gold else None)
        self.assertTrue(any(needle.lower() in error.lower() for error in errors), errors)

    def test_dict_xs_valid(self) -> None:
        self.assertEqual(contract.validate_prediction(base_prediction(), CASE, GOLD_CASE), [])

    def test_bergamot_native_valid(self) -> None:
        self.assertEqual(
            contract.validate_prediction(
                bergamot_prediction("BERGAMOT-NATIVE-ALIGNMENT"), CASE, GOLD_CASE
            ),
            [],
        )

    def test_bergamot_html_valid(self) -> None:
        self.assertEqual(
            contract.validate_prediction(
                bergamot_prediction("BERGAMOT-HTML-PROJECTION"), CASE, GOLD_CASE
            ),
            [],
        )

    def test_ok_requires_primary(self) -> None:
        record = base_prediction()
        record["extracted"]["primary"] = None
        self.assert_errors(record, "OK requires a non-null primary")

    def test_dict_xs_rejects_bergamot_method(self) -> None:
        record = base_prediction()
        record["alignment"]["method"] = "bergamot_native"
        self.assert_errors(record, "requires alignment method")

    def test_reversed_source_offsets(self) -> None:
        record = base_prediction()
        record["alignment"]["source_span"]["start"] = 94
        record["alignment"]["source_span"]["end"] = 89
        self.assert_errors(record, "invalid offset order")

    def test_prediction_rejects_scorer_owned_exact_status(self) -> None:
        record = base_prediction()
        record["alignment"]["scoring"]["mwe_discovery"] = "EXACT"
        self.assert_errors(record, "EXACT")

    def test_input_mode_source_kind_mismatch(self) -> None:
        record = base_prediction()
        record["alignment"]["source_kind"] = "given_span"
        self.assert_errors(record, "requires source_kind tap")

    def test_missing_na_reason(self) -> None:
        record = base_prediction()
        record["alignment"]["scoring"]["na_reason"] = None
        self.assert_errors(record, "na_reason")

    def test_dict_xs_fake_english_span(self) -> None:
        record = base_prediction()
        record["alignment"]["target_en_span"] = {"surface": "woman", "start": 0, "end": 5}
        self.assert_errors(record, "must not fabricate an English span")

    def test_extracted_alignment_span_mismatch(self) -> None:
        record = bergamot_prediction()
        record["extracted"]["primary"]["target_en_span"] = {
            "surface": "woman",
            "start": 8,
            "end": 13,
        }
        self.assert_errors(record, "must equal alignment.target_en_span")

    def test_machine_translation_hash_mismatch(self) -> None:
        record = bergamot_prediction()
        record["machine_translation"]["sha256"] = "0" * 64
        self.assert_errors(record, "sha256 does not match")

    def test_target_span_out_of_bounds(self) -> None:
        record = bergamot_prediction()
        record["alignment"]["target_en_span"]["end"] = 1000
        record["extracted"]["primary"]["target_en_span"]["end"] = 1000
        record["machine_translation"]["extracted_target_spans"][0]["end"] = 1000
        self.assert_errors(record, "outside UTF-16 length")


    def test_bergamot_tap_only_mwe_preserves_discovered_span(self) -> None:
        record = base_prediction("BERGAMOT-NATIVE-ALIGNMENT")
        input_record = INPUTS["LEF-0004"]
        gold_record = GOLD["LEF-0004"]
        text = "He stood in front of her."
        start = text.index("in front of")
        target = {"surface": "in front of", "start": start, "end": start + len("in front of")}
        discovered = {
            "surface": gold_record["alignment"]["mwe_span"]["surface"],
            "start": gold_record["alignment"]["mwe_span"]["start_utf16"],
            "end": gold_record["alignment"]["mwe_span"]["end_utf16"],
        }
        record["case_id"] = "LEF-0004"
        record["input"]["case_sha256"] = LINE_HASHES["LEF-0004"]
        record["input"]["input_mode"] = "tap_only"
        record["extracted"]["primary"] = {
            "translation": "in front of",
            "source_mwe_span": discovered,
            "target_en_span": target,
            "score": 0.8,
        }
        record["machine_translation"] = {
            "text": text,
            "sha256": hashlib.sha256(text.encode("utf-8")).hexdigest(),
            "source_language": "es",
            "target_language": "en",
            "coordinate_system": "utf16_code_units",
            "offset_conversion": "UTF-16 code units; no conversion",
            "raw_alignment": {"matrix": [[0.8]]},
            "html_projection": None,
            "extracted_target_spans": [target],
        }
        record["alignment"] = {
            "method": "bergamot_native",
            "source_kind": "tap",
            "source_span": {"surface": "delante", "start": 47, "end": 54},
            "discovered_mwe_span": discovered,
            "target_en_span": target,
            "source_coordinate_system": "utf16_code_units",
            "target_coordinate_system": "utf16_code_units",
            "offset_conversion": "UTF-16 code units; no conversion",
            "evidence_status": "PRESENT",
            "scoring": {
                "mwe_discovery": "UNSCORED",
                "target_en_alignment": "NOT_EVALUATED",
                "na_reason": "english_gold_not_annotated",
            },
        }
        self.assertEqual(contract.validate_prediction(record, input_record, gold_record), [])

    def test_scoring_exact_requires_spans(self) -> None:
        schema = json.loads((ROOT / "schemas/scoring-v1.schema.json").read_text(encoding="utf-8"))
        validator = Draft202012Validator(schema, format_checker=FormatChecker())
        record = {
            "schema_version": "lexical-eval-scoring-v1",
            "case_id": "LEF-0001",
            "experiment_id": "DICT-XS-DESKTOP-01",
            "prediction_schema_version": "lexical-eval-prediction-v3",
            "scorer": {
                "name": "scorer",
                "revision": "1",
                "runtime": "mac",
                "config_sha256": "0" * 64,
            },
            "translation": {"status": "CORRECT", "matched_acceptable_index": 0},
            "mwe_discovery": {
                "status": "EXACT",
                "gold_span": None,
                "predicted_span": None,
            },
            "target_en_alignment": {
                "status": "NOT_EVALUATED",
                "gold_span": None,
                "predicted_span": None,
            },
            "source_consistency": {"status": "MATCHES_INPUT", "predicted_span": None},
        }
        self.assertTrue(list(validator.iter_errors(record)))

    def test_scoring_valid_exact_with_spans(self) -> None:
        schema = json.loads((ROOT / "schemas/scoring-v1.schema.json").read_text(encoding="utf-8"))
        validator = Draft202012Validator(schema, format_checker=FormatChecker())
        span = {"surface": "mujer", "start": 89, "end": 94}
        record = {
            "schema_version": "lexical-eval-scoring-v1",
            "case_id": "LEF-0001",
            "experiment_id": "DICT-XS-DESKTOP-01",
            "prediction_schema_version": "lexical-eval-prediction-v3",
            "scorer": {
                "name": "scorer",
                "revision": "1",
                "runtime": "mac",
                "config_sha256": "0" * 64,
            },
            "translation": {"status": "CORRECT", "matched_acceptable_index": 0},
            "mwe_discovery": {
                "status": "NOT_APPLICABLE_SINGLE_WORD",
                "gold_span": None,
                "predicted_span": None,
            },
            "target_en_alignment": {
                "status": "NOT_EVALUATED",
                "gold_span": None,
                "predicted_span": None,
            },
            "source_consistency": {"status": "MATCHES_INPUT", "predicted_span": span},
        }
        self.assertEqual(list(validator.iter_errors(record)), [])


if __name__ == "__main__":
    unittest.main()
