#!/usr/bin/env python3
"""Gold-free unit tests for SIMALIGN-DESKTOP-01."""

from __future__ import annotations

import json
import unittest
from pathlib import Path

from simalign_adapter import encode_for_model, load_aligner, process_case
from simalign_core import (
    InputError,
    InvalidEvidence,
    ensure_unique_case_ids,
    extract_target_span,
    overlapping_source_indices,
    parse_source_span,
    tokenize,
    utf16_len,
    utf16_slice,
    verify_frozen_mt,
)

BASE_DIR = Path(__file__).resolve().parent


class FakeEncoding(dict):
    def __init__(self, input_ids, word_ids) -> None:
        super().__init__(input_ids=input_ids)
        self._word_ids = word_ids

    def word_ids(self):
        return self._word_ids


class FakeTokenizer:
    model_max_length = 512
    do_lower_case = False

    def __init__(self, width: int = 1) -> None:
        self.width = width

    def tokenize(self, word: str) -> list[str]:
        return [f"<{word}>"] * self.width

    def __call__(self, words, **kwargs):
        assert kwargs.get("is_split_into_words") is True
        ids = [101]
        word_ids = [None]
        for index, _word in enumerate(words):
            for _ in range(self.width):
                ids.append(1000 + index)
                word_ids.append(index)
        ids.append(102)
        word_ids.append(None)
        return FakeEncoding(ids, word_ids)

    def convert_ids_to_tokens(self, ids):
        return [f"t{token_id}" for token_id in ids]


class RaisingAligner:
    def get_word_aligns(self, source, target):
        raise RuntimeError("synthetic inference failure")


class TokenizerAndSpanTests(unittest.TestCase):
    def test_accent_and_combining_mark_offsets(self) -> None:
        text = "cafe\u0301 y señá"
        tokens = tokenize(text)
        self.assertEqual([token["surface"] for token in tokens], ["cafe\u0301", "y", "señá"])
        for token in tokens:
            self.assertEqual(
                utf16_slice(text, token["start_utf16"], token["end_utf16"]),
                token["surface"],
            )
        self.assertEqual(utf16_len("cafe\u0301"), 5)

    def test_supplementary_unicode_offsets(self) -> None:
        text = "x 😀 y"
        tokens = tokenize(text)
        emoji = [token for token in tokens if token["surface"] == "😀"][0]
        self.assertEqual((emoji["start_utf16"], emoji["end_utf16"]), (2, 4))
        self.assertEqual(utf16_slice(text, 2, 4), "😀")
        self.assertEqual(tokens[-1]["start_utf16"], 5)

    def test_repeated_identical_words_at_different_positions(self) -> None:
        text = "la casa y la casa"
        tokens = tokenize(text)
        self.assertEqual([token["surface"] for token in tokens], ["la", "casa", "y", "la", "casa"])
        span = parse_source_span(
            text, {"surface": "casa", "start_utf16": 13, "end_utf16": 17}, "tap"
        )
        self.assertEqual(overlapping_source_indices(tokens, span["start"], span["end"]), [4])

    def test_source_span_overlap_is_half_open(self) -> None:
        tokens = tokenize("abc def")
        self.assertEqual(overlapping_source_indices(tokens, 1, 3), [0])
        self.assertEqual(overlapping_source_indices(tokens, 4, 7), [1])
        self.assertEqual(overlapping_source_indices(tokens, 3, 4), [])

    def test_source_span_surface_must_match(self) -> None:
        with self.assertRaises(InputError):
            parse_source_span(
                "abc def", {"surface": "abc", "start_utf16": 0, "end_utf16": 2}, "tap"
            )


class ExtractionTests(unittest.TestCase):
    def _extract(self, text: str, pairs, selected, source_count: int = 1):
        return extract_target_span(text, tokenize(text), pairs, source_count, selected)

    def test_one_to_one(self) -> None:
        result = self._extract("a woman", [[0, 1]], [0])
        self.assertEqual(result["status"], "OK")
        self.assertEqual(result["target_span"], {"surface": "woman", "start": 2, "end": 7})

    def test_one_to_many_contiguous(self) -> None:
        result = self._extract("a woman", [[0, 0], [0, 1]], [0])
        self.assertEqual(result["status"], "OK")
        self.assertEqual(result["target_span"]["surface"], "a woman")

    def test_many_to_one(self) -> None:
        result = self._extract("course", [[0, 0], [1, 0]], [0, 1], source_count=2)
        self.assertEqual(result["status"], "OK")
        self.assertEqual(result["target_span"]["surface"], "course")

    def test_discontiguous_target(self) -> None:
        result = self._extract("good woman here", [[0, 0], [0, 2]], [0])
        self.assertEqual(result["status"], "ABSTAIN")
        self.assertEqual(result["abstention_reason"], "DISCONTIGUOUS_TARGET_ALIGNMENT")
        self.assertEqual(result["linked_target_indices"], [0, 2])
        self.assertEqual(result["linked_target_surfaces"], ["good", "here"])

    def test_empty_alignment(self) -> None:
        result = self._extract("woman", [], [0])
        self.assertEqual(result["status"], "ABSTAIN")
        self.assertEqual(result["abstention_reason"], "NO_ALIGNED_TARGET_TOKEN")

    def test_punctuation_only_tokens_are_trimmed(self) -> None:
        result = self._extract("“woman”", [[0, 0], [0, 1], [0, 2]], [0])
        self.assertEqual(result["status"], "OK")
        self.assertEqual(result["target_span"]["surface"], "woman")
        self.assertEqual(result["trimmed_leading_punctuation_indices"], [0])
        self.assertEqual(result["trimmed_trailing_punctuation_indices"], [2])

    def test_all_punctuation_abstains(self) -> None:
        result = self._extract("...", [[0, 0], [0, 1], [0, 2]], [0])
        self.assertEqual(result["status"], "ABSTAIN")
        self.assertEqual(result["abstention_reason"], "NO_ALIGNED_TARGET_TOKEN")

    def test_invalid_target_index(self) -> None:
        with self.assertRaises(InvalidEvidence):
            self._extract("woman", [[0, 99]], [0])

    def test_invalid_source_index(self) -> None:
        with self.assertRaises(InvalidEvidence):
            self._extract("woman", [[9, 0]], [0])


class AdapterFailureTests(unittest.TestCase):
    def setUp(self) -> None:
        metadata_path = BASE_DIR / "alignment-case-metadata.json"
        input_path = BASE_DIR / "alignment-input.jsonl"
        if not metadata_path.exists() or not input_path.exists():
            self.skipTest("frozen alignment artifacts are not present")
        self.metadata = json.loads(metadata_path.read_text(encoding="utf-8"))
        self.record = json.loads(input_path.read_text(encoding="utf-8").splitlines()[0])
        self.engine = {
            "name": "test",
            "revision": "test",
            "runtime": "test",
            "model_sha256": "0" * 64,
            "config_sha256": "0" * 64,
        }

    def test_changed_mt_text_or_hash_is_rejected(self) -> None:
        changed = dict(self.record)
        changed["mt_text"] = changed["mt_text"] + " changed"
        with self.assertRaises(InputError):
            verify_frozen_mt(changed)

    def test_duplicate_case_ids_are_rejected(self) -> None:
        with self.assertRaises(InputError):
            ensure_unique_case_ids([{"case_id": "LEF-0001"}, {"case_id": "LEF-0001"}])

    def test_inference_failure_emits_error_records(self) -> None:
        outputs, model_input, raw = process_case(
            self.record,
            self.metadata,
            RaisingAligner(),
            FakeTokenizer(),
            self.engine,
            "0" * 64,
        )
        self.assertIn("error", raw)
        for output in outputs.values():
            self.assertEqual(output["status"], "ERROR")
            self.assertEqual(output["error"]["code"], "INFERENCE_FAILURE")
            self.assertIsNone(output["extracted"]["primary"])
        self.assertIn("source_model_input", model_input)

    def test_model_input_truncation_is_detected(self) -> None:
        tokens = [{"surface": f"w{i}", "index": i, "start_utf16": i, "end_utf16": i + 1} for i in range(600)]
        encoded = encode_for_model(FakeTokenizer(), tokens)
        self.assertTrue(encoded["truncated"])
        self.assertGreater(encoded["length"], 512)

    def test_model_loading_failure_is_reported(self) -> None:
        with self.assertRaises(RuntimeError):
            load_aligner(Path("/nonexistent/simalign-mbert-snapshot"))


if __name__ == "__main__":
    unittest.main(verbosity=2)
