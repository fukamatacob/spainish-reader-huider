#!/usr/bin/env python3
"""Negative/positive tests for the dict-xs adapter contract."""
from __future__ import annotations

import json
import pathlib
import tempfile
import unittest

import validate_adapter as adapter
from run_dict_xs import parse_gloss

PROJECT = pathlib.Path(__file__).resolve().parent
INPUT = PROJECT.parent / "v2" / "dev-input.jsonl"
PREDICTIONS = PROJECT / "predictions.jsonl"
SIDECARS = PROJECT / "model-inputs.jsonl"
INPUTS, LINE_HASHES = adapter.shared.load_inputs(INPUT)


def load_jsonl(path: pathlib.Path) -> list[dict]:
    return [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines() if line.strip()]


class AdapterTests(unittest.TestCase):
    def test_parser_single(self) -> None:
        self.assertEqual(parse_gloss("nf. house"), ["house"])

    def test_parser_multiple_and_markdown(self) -> None:
        self.assertEqual(parse_gloss("adv. **quickly, fast** (adv)"), ["quickly", "fast"])

    def test_parser_empty(self) -> None:
        self.assertEqual(parse_gloss("<think>\n\n</think>"), [])

    def test_fake_english_span_in_alternative_rejected(self) -> None:
        record = load_jsonl(PREDICTIONS)[0]
        sidecar = load_jsonl(SIDECARS)[0]
        if not record["extracted"]["alternatives"]:
            record["extracted"]["alternatives"].append(
                {"translation": "x", "source_mwe_span": None, "target_en_span": None, "score": None}
            )
        record["extracted"]["alternatives"][0]["target_en_span"] = {
            "surface": "x", "start": 0, "end": 1
        }
        errors = adapter.validate_record(record, INPUTS[record["case_id"]], sidecar, LINE_HASHES)
        self.assertTrue(any("fabricated English span" in error for error in errors), errors)

    def test_wrong_model_input_sha_rejected(self) -> None:
        record = load_jsonl(PREDICTIONS)[0]
        sidecar = load_jsonl(SIDECARS)[0]
        record["input"]["model_input_sha256"] = "0" * 64
        errors = adapter.validate_record(record, INPUTS[record["case_id"]], sidecar, LINE_HASHES)
        self.assertTrue(any("model_input_sha256 mismatch" in error for error in errors), errors)

    def test_mixed_experiment_ids_rejected(self) -> None:
        predictions = load_jsonl(PREDICTIONS)[:2]
        sidecars = load_jsonl(SIDECARS)[:2]
        predictions[1]["experiment_id"] = "DICTIONARY-BASELINE-01"
        with tempfile.TemporaryDirectory() as tmp:
            pred = pathlib.Path(tmp) / "p.jsonl"
            side = pathlib.Path(tmp) / "s.jsonl"
            pred.write_text("".join(json.dumps(row) + "\n" for row in predictions), encoding="utf-8")
            side.write_text("".join(json.dumps(row) + "\n" for row in sidecars), encoding="utf-8")
            errors, _ = adapter.validate_file(pred, side, INPUT, allow_subset=True)
        self.assertTrue(any("one experiment ID" in error for error in errors), errors)

    def test_positive_full_file(self) -> None:
        errors, counts = adapter.validate_file(PREDICTIONS, SIDECARS, INPUT)
        self.assertEqual(errors, [])
        self.assertEqual(counts["cases"], 120)
        self.assertEqual(counts["status_counts"]["OK"], 120)


if __name__ == "__main__":
    unittest.main()
