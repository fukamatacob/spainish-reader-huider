#!/usr/bin/env python3
"""Synthetic tests for the SEMDEV unowned-target recovery adapter.

These tests exercise the real adapter functions with hand-built similarity
matrices and token maps. They never load a model, touch the corpus or read the
private archive; no sentence text, MT text or reference data is involved.
"""

from __future__ import annotations

import unittest

import numpy as np

import adapter as A


def tokens(*surfaces: str) -> list[dict[str, object]]:
    result: list[dict[str, object]] = []
    offset = 0
    for index, surface in enumerate(surfaces):
        start = offset
        offset += len(surface.encode("utf-16-le")) // 2
        result.append(
            {"index": index, "surface": surface, "start_utf16": start, "end_utf16": offset}
        )
        offset += 1  # single separating space, so spans stay non-adjacent
    return result


def sim_from(rows: list[list[float]]) -> np.ndarray:
    return np.asarray(rows, dtype=np.float64)


class RecoveryTestCase(unittest.TestCase):
    def recover(self, sim, source_surfaces, target_surfaces, source_map, target_map, pairs):
        return A.recover_unowned_targets(
            sim,
            tokens(*source_surfaces),
            tokens(*target_surfaces),
            source_map,
            target_map,
            pairs,
        )

    def test_one_source_many_targets(self) -> None:
        # Source word 0 ("de") is the reverse maximum for both unowned targets.
        sim = sim_from([[0.9, 0.3], [0.2, 0.8], [0.1, 0.2]])
        added, audit = self.recover(
            sim, ["de", "casa"], ["of", "house"], [0, 0, 1], [0, 1], []
        )
        self.assertEqual(added, [[0, 0], [0, 1]])
        self.assertEqual([row["status"] for row in audit], ["ADDED", "ADDED"])
        self.assertEqual({row["source_word"] for row in audit}, {0})

    def test_missing_link_is_recovered(self) -> None:
        sim = sim_from([[0.1, 0.9], [0.9, 0.0]])
        added, audit = self.recover(
            sim, ["perro", "gato"], ["dog", "cat"], [0, 1], [0, 1], [[0, 1]]
        )
        self.assertEqual(added, [[1, 0]])
        self.assertEqual(audit[0]["status"], "ADDED")
        self.assertEqual(audit[0]["source_word"], 1)
        self.assertEqual(audit[0]["pieces"][0]["max_cosine"], 0.9)

    def test_owned_target_is_not_touched(self) -> None:
        # Target 0 already has an incoming edge; a stronger reverse maximum must
        # not reassign it, and target 1 stays unowned but non-positive.
        sim = sim_from([[0.95, 0.0], [0.1, 0.0]])
        added, audit = self.recover(
            sim, ["perro", "gato"], ["dog", "cat"], [0, 1], [0, 1], [[1, 0]]
        )
        self.assertEqual(added, [])
        self.assertEqual([row["target_word"] for row in audit], [1])
        self.assertEqual(audit[0]["reason"], A.REASON_NONPOSITIVE)

    def test_tie_across_source_words_is_rejected(self) -> None:
        sim = sim_from([[0.7], [0.7]])
        added, audit = self.recover(sim, ["de", "que"], ["of"], [0, 1], [0], [])
        self.assertEqual(added, [])
        self.assertEqual(audit[0]["reason"], A.REASON_TIE_ACROSS)
        self.assertEqual(audit[0]["pieces"][0]["tie_source_words"], [0, 1])

    def test_tie_within_one_source_word_is_allowed(self) -> None:
        # Two tied BPE pieces of the same source word project to one lexical word.
        sim = sim_from([[0.6], [0.6], [0.1]])
        added, audit = self.recover(sim, ["de", "casa"], ["of"], [0, 0, 1], [0], [])
        self.assertEqual(added, [[0, 0]])
        self.assertEqual(audit[0]["pieces"][0]["tie_source_words"], [0])

    def test_divergent_pieces_are_rejected(self) -> None:
        # Target word 0 spans two BPE pieces whose maxima disagree on the source.
        sim = sim_from([[0.9, 0.1], [0.1, 0.9]])
        added, audit = self.recover(
            sim, ["de", "casa"], ["of"], [0, 1], [0, 0], []
        )
        self.assertEqual(added, [])
        self.assertEqual(audit[0]["reason"], A.REASON_DIVERGENT)
        self.assertEqual(
            [row["tie_source_words"] for row in audit[0]["pieces"]], [[0], [1]]
        )

    def test_punctuation_target_is_skipped(self) -> None:
        sim = sim_from([[0.9]])
        added, audit = self.recover(sim, ["de"], ["."], [0], [0], [])
        self.assertEqual(added, [])
        self.assertEqual(audit, [])

    def test_nonpositive_evidence_is_rejected(self) -> None:
        for value in (0.0, -0.4):
            sim = sim_from([[value]])
            added, audit = self.recover(sim, ["de"], ["of"], [0], [0], [])
            self.assertEqual(added, [])
            self.assertEqual(audit[0]["reason"], A.REASON_NONPOSITIVE)

    def test_nonlexical_source_owner_is_rejected(self) -> None:
        sim = sim_from([[0.2], [0.9]])
        added, audit = self.recover(sim, ["de", "."], ["of"], [0, 1], [0], [])
        self.assertEqual(added, [])
        self.assertEqual(audit[0]["reason"], A.REASON_SOURCE_NONLEXICAL)

    def test_deterministic_ordering_and_original_pairs_preserved(self) -> None:
        sim = sim_from([[0.9, 0.8], [0.1, 0.2]])
        original = [[0, 1], [1, 0]]
        first = self.recover(sim, ["de", "casa"], ["of", "house"], [0, 1], [0, 1], original)
        second = self.recover(sim, ["de", "casa"], ["of", "house"], [0, 1], [0, 1], original)
        self.assertEqual(first, second)
        self.assertEqual(first[0], [])
        merged = A.candidate_pairs(original, first[0])
        self.assertEqual(merged, sorted([list(pair) for pair in original]))
        # Candidate pairs preserve every original edge.
        self.assertTrue(all(list(pair) in merged for pair in original))

    def test_added_edge_merges_into_sorted_candidate_pairs(self) -> None:
        merged = A.candidate_pairs([[2, 3], [0, 1]], [[1, 0], [1, 2]])
        self.assertEqual(merged, [[0, 1], [1, 0], [1, 2], [2, 3]])


class ValidationTestCase(unittest.TestCase):
    def test_similarity_shape_and_hidden_size(self) -> None:
        source = np.zeros((3, A.HIDDEN_SIZE), dtype=np.float32)
        target = np.zeros((2, A.HIDDEN_SIZE), dtype=np.float32)
        sim = A.similarity_matrix(source, target)
        self.assertEqual(sim.shape, (3, 2))
        self.assertTrue(np.isfinite(sim).all())
        with self.assertRaises(A.EvidenceError):
            A.similarity_matrix(source, np.zeros((2, 4), dtype=np.float32))

    def test_similarity_is_positive_shifted_cosine(self) -> None:
        # Identical unit vectors -> cosine 1.0 -> 1.0 after the pinned transform.
        unit = np.ones((1, A.HIDDEN_SIZE), dtype=np.float32)
        self.assertAlmostEqual(float(A.similarity_matrix(unit, unit)[0, 0]), 1.0, places=5)
        # Opposite vectors -> cosine -1.0 -> 0.0.
        self.assertAlmostEqual(float(A.similarity_matrix(unit, -unit)[0, 0]), 0.0, places=5)

    def test_mutual_argmax_rejects_shape_mismatch(self) -> None:
        with self.assertRaises(A.EvidenceError):
            A.mutual_argmax(np.zeros((3, 2)), [0, 1], [0])

    def test_mutual_argmax_rejects_nonfinite(self) -> None:
        sim = np.asarray([[np.nan]], dtype=np.float64)
        with self.assertRaises(A.EvidenceError):
            A.mutual_argmax(sim, [0], [0])

    def test_recovery_rejects_shape_mismatch(self) -> None:
        with self.assertRaises(A.EvidenceError):
            A.recover_unowned_targets(
                np.zeros((3, 2)), tokens("de"), tokens("of"), [0], [0], []
            )

    def test_recovery_rejects_nonfinite_matrix(self) -> None:
        sim = np.asarray([[np.inf]], dtype=np.float64)
        with self.assertRaises(A.EvidenceError):
            A.recover_unowned_targets(sim, tokens("de"), tokens("of"), [0], [0], [])

    def test_negative_pair_indices_are_rejected(self) -> None:
        sim = np.zeros((1, 1), dtype=np.float64)
        for pair in ([[-1, 0]], [[0, -1]], [[0, 1]], [[1, 0]]):
            with self.assertRaises(A.EvidenceError):
                A.recover_unowned_targets(sim, tokens("de"), tokens("of"), [0], [0], pair)

    def test_validate_pairs_rejects_non_integer_and_malformed(self) -> None:
        for pair in ([[0.0, 0]], [["0", 0]], [[0, 0, 0]], [(0,)], ["x"]):
            with self.assertRaises(A.EvidenceError):
                A.validate_pairs(pair, 1, 1, "test")
        self.assertEqual(A.validate_pairs([[0, 0]], 1, 1, "test"), [[0, 0]])

    def test_flatten_bpe_groups_requires_full_coverage(self) -> None:
        self.assertEqual(A.flatten_bpe_groups([["a"], ["b", "c"]], 2, "t"), [0, 1, 1])
        with self.assertRaises(A.EvidenceError):
            A.flatten_bpe_groups([["a"], []], 2, "t")
        with self.assertRaises(A.EvidenceError):
            A.flatten_bpe_groups([["a"]], 2, "t")

    def test_target_pieces_requires_complete_coverage(self) -> None:
        self.assertEqual(A.target_pieces([0, 0, 1], 2), {0: [0, 1], 1: [2]})
        with self.assertRaises(A.EvidenceError):
            A.target_pieces([0, 0], 2)

    def test_unchanged_extractor_abstains_on_internal_gap(self) -> None:
        target = "one gap two"
        target_tokens = tokens("one", "gap", "two")
        result = A.extract(target, target_tokens, [[0, 0], [0, 2]], 1, [0])
        self.assertEqual(result["status"], "ABSTAIN")
        self.assertEqual(result["abstention_reason"], "DISCONTIGUOUS_TARGET_ALIGNMENT")
        self.assertIsNone(result["primary_translation"])

    def test_unchanged_extractor_returns_contiguous_span(self) -> None:
        target = "the house"
        target_tokens = tokens("the", "house")
        result = A.extract(target, target_tokens, [[0, 0], [0, 1]], 1, [0])
        self.assertEqual(result["status"], "OK")
        self.assertEqual(result["primary_translation"], "the house")

    def test_malformed_record_fails_closed(self) -> None:
        record = {"case_id": "X"}
        with self.assertRaises(A.EvidenceError):
            A.validate_record(record, {})

    def test_record_identity_helper_detects_duplicates(self) -> None:
        with self.assertRaises(A.EvidenceError):
            A.case_ids([{"case_id": "A"}] * A.CASE_COUNT)
        with self.assertRaises(A.EvidenceError):
            A.case_ids([{"case_id": f"C{i}"} for i in range(A.CASE_COUNT - 1)])

    def test_extractor_pin_is_enforced(self) -> None:
        self.assertEqual(
            A.EXTRACTOR_SHA256,
            "cae79b3120b5dc0e2490993cb8d633549187f3d057bf90f411046900a548d080",
        )


if __name__ == "__main__":
    unittest.main(verbosity=2)
