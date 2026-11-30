#!/usr/bin/env python3
"""Synthetic tests for MWE source-unit candidate generation and selectors."""

from __future__ import annotations

import json
import tempfile
import unittest
from pathlib import Path

from mwe_core import (
    DB_SHA256,
    INPUT_SHA256,
    InventoryIndex,
    MweError,
    candidate_status,
    check_span,
    load_tap_only,
    select_longest,
    select_unique,
    sha256_bytes,
    tap_token_indices,
    tokenize,
    utf16_slice,
)


def entry(entry_id: str, surface: str, tokens: list[str], source_type: str = "E") -> dict:
    return {
        "entry_id": entry_id,
        "source_type": source_type,
        "surface": surface,
        "tokens": tokens,
        "lexical_token_count": sum(1 for token in tokens if any(char.isalnum() for char in token)),
    }


def index(entries: list[dict]) -> InventoryIndex:
    by_tokens = {}
    for item in entries:
        by_tokens.setdefault(tuple(item["tokens"]), []).append(item["entry_id"])
    sequences = [
        {"tokens": list(tokens), "entry_ids": ids}
        for tokens, ids in sorted(by_tokens.items())
    ]
    return InventoryIndex(entries, sequences)


def candidates(index_obj: InventoryIndex, sentence: str, tap_word: str):
    tokens = tokenize(sentence)
    tap = next(item for item in tokens if item.surface == tap_word)
    start, end = tap_token_indices(tokens, {
        "surface": tap.surface, "start_utf16": tap.start_utf16, "end_utf16": tap.end_utf16
    })
    return index_obj.generate(sentence, tokens, start, end), index_obj.exhaustive(sentence, tokens, start, end)


class TokenizerTests(unittest.TestCase):
    def test_offsets_accents_and_supplementary(self) -> None:
        text = "cafe\u0301 😀 señal"
        tokens = tokenize(text)
        self.assertEqual(tokens[0].surface, "cafe\u0301")
        self.assertEqual((tokens[1].start_utf16, tokens[1].end_utf16), (6, 8))
        self.assertEqual(tokens[2].surface, "señal")
        for token in tokens:
            self.assertEqual(utf16_slice(text, token.start_utf16, token.end_utf16), token.surface)

    def test_punctuation_and_apostrophe(self) -> None:
        tokens = tokenize("Lucas's, ¡hola!")
        self.assertEqual([token.surface for token in tokens], ["Lucas's", ",", "¡", "hola", "!"])

    def test_malformed_span_rejected(self) -> None:
        with self.assertRaises(MweError):
            check_span("abc", {"surface": "ab", "start_utf16": 0, "end_utf16": 3}, "bad")


class CandidateTests(unittest.TestCase):
    def test_tap_first_middle_last(self) -> None:
        idx = index([entry("E:1", "sin embargo", ["sin", "embargo"])])
        for tap in ("sin", "embargo"):
            candidates_, exhaustive = candidates(idx, "sin embargo fin", tap)
            self.assertEqual(candidates_, exhaustive)
            self.assertEqual(len(candidates_), 1)
            self.assertEqual(candidates_[0]["surface"], "sin embargo")

    def test_function_word_tap(self) -> None:
        idx = index([entry("E:1", "a pesar de", ["a", "pesar", "de"])])
        candidates_, exhaustive = candidates(idx, "a pesar de todo", "pesar")
        self.assertEqual(candidates_, exhaustive)
        self.assertEqual(len(candidates_), 1)

    def test_nested_and_overlapping(self) -> None:
        idx = index([
            entry("E:1", "la casa", ["la", "casa"]),
            entry("E:2", "la casa azul", ["la", "casa", "azul"]),
            entry("E:3", "casa azul", ["casa", "azul"]),
        ])
        candidates_, exhaustive = candidates(idx, "la casa azul", "casa")
        self.assertEqual(candidates_, exhaustive)
        self.assertEqual(len(candidates_), 3)

    def test_equal_length_ambiguous(self) -> None:
        idx = index([
            entry("E:1", "a b", ["a", "b"]),
            entry("E:2", "b c", ["b", "c"]),
        ])
        candidates_, _ = candidates(idx, "a b c", "b")
        self.assertEqual(candidate_status(candidates_), "MULTIPLE")
        tap = {"surface": "b", "start_utf16": 2, "end_utf16": 3}
        unique = select_unique(candidates_, tap)
        longest = select_longest(candidates_, tap)
        self.assertEqual(unique["status"], "AMBIGUOUS")
        self.assertEqual(longest["status"], "AMBIGUOUS")

    def test_repeated_occurrences(self) -> None:
        idx = index([entry("E:1", "la casa", ["la", "casa"])])
        sentence = "la casa y la casa"
        tokens = tokenize(sentence)
        casa_indices = [token.index for token in tokens if token.surface == "casa"]
        self.assertEqual(len(casa_indices), 2)
        observed = []
        for token_index in casa_indices:
            tap = tokens[token_index]
            start, end = tap_token_indices(tokens, {
                "surface": tap.surface, "start_utf16": tap.start_utf16, "end_utf16": tap.end_utf16
            })
            optimized = idx.generate(sentence, tokens, start, end)
            exhaustive = idx.exhaustive(sentence, tokens, start, end)
            self.assertEqual(optimized, exhaustive)
            self.assertEqual(len(optimized), 1)
            observed.append(optimized[0]["start_utf16"])
        self.assertEqual(len(set(observed)), 2)

    def test_punctuation_break(self) -> None:
        idx = index([entry("E:1", "sin embargo", ["sin", "embargo"])])
        candidates_, exhaustive = candidates(idx, "sin, embargo", "sin")
        self.assertEqual(candidates_, exhaustive)
        self.assertEqual(candidates_, [])

    def test_case_and_accent(self) -> None:
        idx = index([entry("E:1", "sin embargo", ["sin", "embargo"])])
        candidates_, exhaustive = candidates(idx, "Sin EMBARGO", "Sin")
        self.assertEqual(candidates_, exhaustive)
        self.assertEqual(len(candidates_), 1)

    def test_supplementary_code_point(self) -> None:
        idx = index([entry("E:1", "😀 fin", ["😀", "fin"])])
        candidates_, exhaustive = candidates(idx, "x 😀 fin", "😀")
        self.assertEqual(candidates_, exhaustive)
        self.assertEqual(candidates_[0]["surface"], "😀 fin")

    def test_false_substring(self) -> None:
        idx = index([entry("E:1", "la casa", ["la", "casa"])])
        candidates_, exhaustive = candidates(idx, "laca sa", "laca")
        self.assertEqual(candidates_, exhaustive)
        self.assertEqual(candidates_, [])

    def test_duplicate_entries(self) -> None:
        idx = index([
            entry("E:1", "sin embargo", ["sin", "embargo"], "E"),
            entry("F:2", "sin embargo", ["sin", "embargo"], "F"),
        ])
        candidates_, _ = candidates(idx, "sin embargo", "sin")
        self.assertEqual(len(candidates_), 1)
        self.assertEqual([item["entry_id"] for item in candidates_[0]["entries"]], ["E:1", "F:2"])

    def test_no_candidate_and_tap_only(self) -> None:
        idx = index([entry("E:1", "la casa", ["la", "casa"])])
        candidates_, _ = candidates(idx, "otra cosa", "otra")
        self.assertEqual(candidates_, [])
        self.assertEqual(candidate_status(candidates_), "NO_CANDIDATE")
        self.assertEqual(select_unique(candidates_, {"surface": "otra", "start_utf16": 0, "end_utf16": 4})["status"], "TAP_ONLY")


class InputTests(unittest.TestCase):
    def test_changed_input_hash_rejected(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "input.jsonl"
            path.write_bytes(b"{}\n")
            with self.assertRaises(MweError):
                load_tap_only(path)


if __name__ == "__main__":
    unittest.main(verbosity=2)
