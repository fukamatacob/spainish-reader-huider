#!/usr/bin/env python3
"""Model-free tests for the B benchmark preparation layer."""

from __future__ import annotations

import json
import tempfile
import unittest
from pathlib import Path

from benchmark_common import (
    INPUT_SHA256,
    build_alignment_input,
    canonical_json,
    check_span,
    localize_prediction,
    model_visible,
    pair_mt_conflicts,
    sha256_bytes,
    sha256_text,
    validate_input,
)
from compare_benchmark_runs import semantic

BASE_DIR = Path(__file__).resolve().parent
ACCEPTED_INPUT = BASE_DIR.parent / "local-artifacts" / "final" / "generalization-input.jsonl"


class SpanTests(unittest.TestCase):
    def test_utf16_span_variants(self) -> None:
        text = "Hola mundo."
        check_span(text, {"surface": "mundo", "start_utf16": 5, "end_utf16": 10}, "utf16")
        check_span(text, {"surface": "mundo", "start": 5, "end": 10}, "plain")
        with self.assertRaises(Exception):
            check_span(text, {"surface": "mundo", "start": 4, "end": 10}, "bad")

    def test_surrogate_split_rejected(self) -> None:
        with self.assertRaises(Exception):
            check_span("😀", {"surface": "😀", "start_utf16": 1, "end_utf16": 2}, "surrogate")

    def test_combining_boundary_rejected(self) -> None:
        text = "cafe\u0301"
        with self.assertRaises(Exception):
            check_span(text, {"surface": "e", "start_utf16": 3, "end_utf16": 4}, "combining")


class MTAndLocalizationTests(unittest.TestCase):
    def test_pair_mt_identity(self) -> None:
        same = [
            {"case_id": "GEN-0001", "sentence": "s", "mt_text": "x", "mt_sha256": sha256_text("x")},
            {"case_id": "GEN-0002", "sentence": "s", "mt_text": "x", "mt_sha256": sha256_text("x")},
        ]
        self.assertEqual(pair_mt_conflicts(same), [])
        different = [
            {"case_id": "GEN-0001", "sentence": "s", "mt_text": "x", "mt_sha256": sha256_text("x")},
            {"case_id": "GEN-0002", "sentence": "s", "mt_text": "y", "mt_sha256": sha256_text("y")},
        ]
        self.assertEqual(len(pair_mt_conflicts(different)), 1)

    def test_model_visible_projection(self) -> None:
        row = {
            "sentence": "Hola mundo.",
            "tap": {"surface": "mundo", "start_utf16": 5, "end_utf16": 10},
            "given_span": None,
            "case_id": "GEN-0001",
            "input_mode": "tap_only",
        }
        visible = model_visible(row)
        self.assertEqual(set(visible), {"sentence", "tap", "given_span"})
        self.assertEqual(visible["given_span"], None)

    def test_alignment_input_join(self) -> None:
        sentence = "Hola mundo."
        tap = {"surface": "mundo", "start_utf16": 5, "end_utf16": 10}
        bundle = {
            "rows": [
                {
                    "case_id": "GEN-0001",
                    "input_mode": "tap_only",
                    "sentence": sentence,
                    "tap": tap,
                    "given_span": None,
                }
            ],
            "line_hashes": {"GEN-0001": "a" * 64},
            "model_hashes": {"GEN-0001": "b" * 64},
            "input_sha256": INPUT_SHA256,
        }
        mt = [
            {
                "case_id": "GEN-0001",
                "sentence": sentence,
                "mt_text": "Hello world.",
                "mt_sha256": sha256_text("Hello world."),
            }
        ]
        alignment, metadata = build_alignment_input(bundle, mt, "c" * 64)
        self.assertEqual(set(alignment[0]), {
            "case_id", "input_mode", "sentence", "tap", "given_span", "mt_text", "mt_sha256"
        })
        self.assertEqual(metadata["mt_only_sha256"], "c" * 64)
        self.assertEqual(metadata["cases"]["GEN-0001"]["case_sha256"], "a" * 64)
        self.assertEqual(metadata["cases"]["GEN-0001"]["model_input_sha256"], "b" * 64)

    def test_raw_probe_semantic_comparison_excludes_only_timing(self) -> None:
        first = {
            "case_id": "GEN-0001",
            "translation": "Hello.",
            "translate_ms": 1.0,
            "total_ms": 2.0,
            "alignments": [[0.5]],
        }
        second = {
            "case_id": "GEN-0001",
            "translation": "Hello.",
            "translate_ms": 9.0,
            "total_ms": 10.0,
            "alignments": [[0.5]],
        }
        self.assertEqual(semantic(first), semantic(second))
        changed = dict(second)
        changed["alignments"] = [[0.4]]
        self.assertNotEqual(semantic(first), semantic(changed))

    def test_localize_preserves_mt_and_adds_local_metadata(self) -> None:
        record = {
            "schema_version": "lexical-eval-prediction-v3",
            "case_id": "GEN-0001",
            "experiment_id": "BERGAMOT-NATIVE-ALIGNMENT",
            "input": {"dataset": "lexical-eval-dev-v2"},
            "machine_translation": {"text": "Hello world.", "sha256": sha256_text("Hello world.")},
            "status": "OK",
        }
        localized = localize_prediction(
            record,
            method="native",
            input_sha256=INPUT_SHA256,
            case_sha256="d" * 64,
        )
        self.assertEqual(localized["schema_version"], "generalization-prediction-v1")
        self.assertEqual(localized["input"]["dataset"], "lexical-eval-generalization-v1")
        self.assertEqual(localized["machine_translation"], record["machine_translation"])
        self.assertEqual(localized["benchmark"]["method"], "native")


@unittest.skipUnless(ACCEPTED_INPUT.exists(), "accepted local input not present")
class AcceptedInputTests(unittest.TestCase):
    def test_accepted_input_hash_and_counts(self) -> None:
        bundle = validate_input(ACCEPTED_INPUT)
        self.assertEqual(bundle["input_sha256"], INPUT_SHA256)
        self.assertEqual(bundle["records"], 120)
        self.assertEqual(bundle["unique_sentences"], 100)
        self.assertEqual(bundle["tap_only"], 100)
        self.assertEqual(bundle["given_span"], 20)
        self.assertEqual(bundle["mwe_pairs"], 20)

    def test_changed_input_hash_rejected(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "input.jsonl"
            path.write_bytes(ACCEPTED_INPUT.read_bytes() + b" ")
            with self.assertRaises(Exception):
                validate_input(path)


if __name__ == "__main__":
    unittest.main(verbosity=2)
