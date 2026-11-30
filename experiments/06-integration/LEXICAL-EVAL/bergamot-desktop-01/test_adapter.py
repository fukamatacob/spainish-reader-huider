#!/usr/bin/env python3
"""Unit tests for the Bergamot lexical-eval adapter."""
from __future__ import annotations

import json
import sys
import unittest
from pathlib import Path

EXPERIMENT_DIR = Path(__file__).resolve().parent
V2_DIR = EXPERIMENT_DIR.parent / "v2"
sys.path.insert(0, str(V2_DIR / "tools"))
sys.path.insert(0, str(EXPERIMENT_DIR))

import run_bergamot as adapter  # noqa: E402
from validate_predictions import validate_prediction  # noqa: E402


def synthetic_probe() -> dict:
    return {
        "case_id": "LEF-0001",
        "translation": "a woman.",
        "source_text": "mujer",
        "source_tokens": [
            {"sentence": 0, "word": 0, "begin": 0, "end": 4, "surface": "muj"},
            {"sentence": 0, "word": 1, "begin": 4, "end": 5, "surface": "er"},
        ],
        "target_tokens": [
            {"sentence": 0, "word": 0, "begin": 0, "end": 1, "surface": "a"},
            {"sentence": 0, "word": 1, "begin": 1, "end": 6, "surface": " woman"},
            {"sentence": 0, "word": 2, "begin": 6, "end": 7, "surface": "."},
        ],
        "alignments": [[[0.9, 0.1], [0.1, 0.9], [0.1, 0.9]]],
        "html_projection": "a <em>woman</em>.",
        "html_error": None,
        "html_source_matches": True,
        "translate_ms": 1.0,
        "total_ms": 1.1,
    }


def synthetic_row() -> dict:
    return {
        "case_id": "LEF-0001",
        "input_mode": "tap_only",
        "sentence": "La mujer.",
        "tap": {"surface": "mujer", "start_utf16": 3, "end_utf16": 8},
    }


class AdapterTests(unittest.TestCase):
    def test_utf16_utf8_roundtrip(self) -> None:
        text = "café 😀 niño"
        offsets = []
        position = 0
        for character in text:
            offsets.append(position)
            position += 2 if ord(character) > 0xFFFF else 1
        offsets.append(position)
        for offset in offsets:
            byte_offset = adapter.utf16_to_utf8_offset(text, offset)
            self.assertEqual(adapter.utf8_to_utf16_offset(text, byte_offset), offset)

    def test_model_input_hash_is_canonical(self) -> None:
        row = synthetic_row()
        expected = adapter.sha256_bytes(
            json.dumps(
                {
                    "given_span": None,
                    "sentence": "La mujer.",
                    "tap": {"end_utf16": 8, "start_utf16": 3, "surface": "mujer"},
                },
                ensure_ascii=False,
                sort_keys=True,
                separators=(",", ":"),
            ).encode("utf-8")
        )
        self.assertEqual(adapter.model_input_hash(adapter.model_visible(row)), expected)

    def test_native_extraction_uses_argmax(self) -> None:
        span, error = adapter.native_extraction(synthetic_probe(), 0, 4)
        self.assertIsNone(error)
        self.assertEqual(span["surface"], "a")
        self.assertEqual((span["start"], span["end"]), (0, 1))

    def test_native_extraction_no_candidate(self) -> None:
        probe = synthetic_probe()
        probe["alignments"] = [[[0.1, 0.9], [0.1, 0.9], [0.1, 0.9]]]
        span, error = adapter.native_extraction(probe, 0, 4)
        self.assertIsNone(span)
        self.assertEqual(error, "NO_ALIGNED_TARGET_TOKEN")

    def test_html_extraction(self) -> None:
        span, error = adapter.html_extraction(synthetic_probe())
        self.assertIsNone(error)
        self.assertEqual(span["surface"], "woman")
        self.assertEqual((span["start"], span["end"]), (2, 7))

    def test_html_extraction_missing_tag(self) -> None:
        probe = synthetic_probe()
        probe["html_projection"] = "a woman."
        span, error = adapter.html_extraction(probe)
        self.assertIsNone(span)
        self.assertEqual(error, "HTML_TAG_NOT_PROJECTED")

    def test_html_extraction_multibyte_offsets(self) -> None:
        probe = synthetic_probe()
        probe["translation"] = "café woman."
        probe["html_projection"] = "café <em>woman</em>."
        span, error = adapter.html_extraction(probe)
        self.assertIsNone(error)
        self.assertEqual(span["surface"], "woman")
        self.assertEqual((span["start"], span["end"]), (5, 10))

    def test_record_passes_gold_free_contract(self) -> None:
        row = synthetic_row()
        probe = synthetic_probe()
        span, error = adapter.native_extraction(probe, 0, 4)
        self.assertIsNone(error)
        record = adapter.make_prediction(
            row,
            probe,
            {"LEF-0001": "0" * 64},
            adapter.EXPERIMENT_NATIVE,
            adapter.METHOD_NATIVE,
            span,
            None,
            2.0,
            100,
            "1" * 64,
            adapter.INPUT_SHA256,
        )
        self.assertEqual(record["schema_version"], "lexical-eval-prediction-v3")
        self.assertEqual(record["input"]["case_sha256"], "0" * 64)
        self.assertEqual(validate_prediction(record, row, gold_record=None), [])

    def test_model_hash_width(self) -> None:
        self.assertEqual(len(adapter.MODEL_SHA256), 64)
        self.assertEqual(adapter.MODEL_SHA256, "4aed7734152ae0045d1a69ae49c86cfda18f53c61f90e95e1d1de1c7c7c3b033")


if __name__ == "__main__":
    unittest.main()
