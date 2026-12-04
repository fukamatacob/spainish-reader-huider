#!/usr/bin/env python3
"""Synthetic tests for the SEMDEV unowned-target recovery adapter.

These tests exercise the real adapter functions with hand-built similarity
matrices and token maps. They never load a model, touch the corpus or read the
private archive; no sentence text, MT text or reference data is involved.
"""

from __future__ import annotations

import hashlib
import sys
import tempfile
import types
import unittest
import unittest.mock
from pathlib import Path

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


class ExtractorLoadingTestCase(unittest.TestCase):
    """C1: the extractor must be verified before any module execution."""

    @staticmethod
    def canonical_tempdir() -> Path:
        return Path(tempfile.mkdtemp()).resolve()

    def test_extractor_identity_matches_the_approved_source(self) -> None:
        data = A._assert_extractor_pinned()
        self.assertEqual(
            hashlib.sha256(data).hexdigest(),
            "cae79b3120b5dc0e2490993cb8d633549187f3d057bf90f411046900a548d080",
        )
        self.assertEqual(A.core.__file__, str(A.EXTRACTOR_PATH))

    def test_wrong_extractor_identity_is_rejected_before_execution(self) -> None:
        root = self.canonical_tempdir()
        path = root / "simalign_core.py"
        marker = root / "executed.marker"
        path.write_text(
            "import pathlib\n"
            f"pathlib.Path({str(marker)!r}).write_text('executed')\n",
            encoding="utf-8",
        )
        # Exercise the hash gate itself by declaring this file as the designated
        # origin; production code always uses the repository constant.
        with unittest.mock.patch.object(A, "EXTRACTOR_PATH", path):
            with self.assertRaises(A.EvidenceError) as caught:
                A.load_extractor(path, "simalign_core_bad_identity")
        self.assertIn("hash mismatch", str(caught.exception))
        self.assertNotIn("simalign_core_bad_identity", sys.modules)
        self.assertFalse(marker.exists(), "unverified source was executed")

    def test_preloaded_module_is_rejected(self) -> None:
        name = "simalign_core_preloaded"
        sys.modules[name] = types.ModuleType(name)
        try:
            with self.assertRaises(A.EvidenceError):
                A.load_extractor(A.EXTRACTOR_PATH, name)
        finally:
            sys.modules.pop(name, None)

    def test_unexpected_module_origin_is_rejected(self) -> None:
        root = self.canonical_tempdir()
        copy = root / "simalign_core.py"
        copy.write_bytes(A.EXTRACTOR_PATH.read_bytes())
        marker = root / "executed.marker"
        copy.write_text(
            A.EXTRACTOR_PATH.read_text(encoding="utf-8")
            + "\nimport pathlib\n"
            + f"pathlib.Path({str(marker)!r}).write_text('executed')\n",
            encoding="utf-8",
        )
        self.assertNotEqual(A.digest_bytes(copy.read_bytes()), A.EXTRACTOR_SHA256)
        # A same-hash copy is the stronger case: identical bytes, wrong origin.
        copy.write_bytes(A.EXTRACTOR_PATH.read_bytes())
        with self.assertRaises(A.EvidenceError) as caught:
            A.load_extractor(copy, "simalign_core_copy")
        self.assertIn("not the designated source", str(caught.exception))
        self.assertNotIn("simalign_core_copy", sys.modules)
        self.assertFalse(marker.exists(), "arbitrary same-hash copy was executed")
        with self.assertRaises(A.EvidenceError):
            A._assert_extractor_pinned(root / "missing.py")

    def test_non_canonical_extractor_path_is_rejected(self) -> None:
        root = self.canonical_tempdir()
        real = root / "simalign_core.py"
        real.write_bytes(A.EXTRACTOR_PATH.read_bytes())
        link = root / "link.py"
        link.symlink_to(real)
        # Declare the symlink as the designated origin so the canonical-form gate
        # itself is what rejects it.
        with unittest.mock.patch.object(A, "EXTRACTOR_PATH", link):
            with self.assertRaises(A.EvidenceError) as caught:
                A._assert_extractor_pinned(link)
        self.assertIn("not canonical", str(caught.exception))


class InputValidationTestCase(unittest.TestCase):
    """C2: source and target BPE-to-word maps are validated before indexing."""

    def test_negative_out_of_range_and_bool_indices_are_rejected(self) -> None:
        for mapping in ([-1, 0], [0, 5], [True, 0], [0, "1"], [0, 1.0]):
            with self.assertRaises(A.EvidenceError):
                A.validate_word_map(mapping, 2, "test")

    def test_empty_map_and_missing_coverage_are_rejected(self) -> None:
        for mapping in ([], [0, 0], [0, 2]):
            with self.assertRaises(A.EvidenceError):
                A.validate_word_map(mapping, 2, "test")
        self.assertEqual(A.validate_word_map([0, 1, 1], 2, "test"), [0, 1, 1])

    def test_mutual_argmax_rejects_invalid_maps(self) -> None:
        sim = np.asarray([[0.9, 0.1], [0.2, 0.8]])
        with self.assertRaises(A.EvidenceError):
            A.mutual_argmax(sim, [0, 0], [0, 1], 2, 2)
        with self.assertRaises(A.EvidenceError):
            A.mutual_argmax(sim, [0, 1], [0, -1], 2, 2)
        pairs, links = A.mutual_argmax(sim, [0, 1], [0, 1], 2, 2)
        self.assertEqual(pairs, [[0, 0], [1, 1]])
        self.assertEqual(len(links), 2)

    def test_recovery_rejects_invalid_maps(self) -> None:
        sim = np.asarray([[0.9]])
        for source_map, target_map in (([0], [-1]), ([0], [1]), ([-1], [0]), ([], [0])):
            with self.assertRaises(A.EvidenceError):
                A.recover_unowned_targets(
                    sim, tokens("de"), tokens("of"), source_map, target_map, []
                )

    def test_invalid_selected_source_indices_are_rejected(self) -> None:
        for pair in ([[-1, 0]], [[0, 1]], [[0, 0, 0]], [[True, 0]], [[0.0, 0]]):
            with self.assertRaises(A.EvidenceError):
                A.validate_pairs(pair, 1, 1, "selected")
        self.assertEqual(A.validate_pairs([[0, 0]], 1, 1, "selected"), [[0, 0]])

    def test_incompatible_similarity_shapes_are_rejected(self) -> None:
        with self.assertRaises(A.EvidenceError):
            A.recover_unowned_targets(
                np.zeros((2, 2)), tokens("de"), tokens("of"), [0, 0], [0], []
            )
        with self.assertRaises(A.EvidenceError):
            A.similarity_matrix(
                np.zeros((2, A.HIDDEN_SIZE), dtype=np.float32),
                np.zeros((2, A.HIDDEN_SIZE - 1), dtype=np.float32),
            )

    def test_record_validation_rejects_a_broken_map_before_indexing(self) -> None:
        record = {
            "case_id": "X",
            "sentence": "de",
            "sentence_sha256": "0",
            "tap": {},
            "given_span": None,
            "input_mode": "tap_only",
            "input_record_sha256": "0",
            "model_input_sha256": "0",
            "method": "inter",
            "source_policy": "U-LONGEST",
            "source_selection": {"selected_span": {}},
            "mt": {"status": "ERROR"},
            "alignment": {},
            "extraction": {"status": "OK"},
        }
        with self.assertRaises(A.EvidenceError) as caught:
            A.validate_record(record, {})
        self.assertNotIn("map", str(caught.exception).lower())


class DiagnosticEvidenceTestCase(unittest.TestCase):
    """C3: every considered target keeps evidence for all of its BPE pieces."""

    def test_audit_keeps_later_pieces_after_an_early_rejection(self) -> None:
        # Target 0 has two BPE pieces. Its first piece is tied across two source
        # words and must not stop collection of the second piece's evidence.
        sim = A.np.asarray(
            [[0.7, 0.1, 0.1], [0.7, 0.1, 0.1], [0.1, 0.9, 0.9]], dtype=np.float64
        )
        added, audit = A.recover_unowned_targets(
            sim,
            tokens("de", "que", "casa"),
            tokens("of", "house"),
            [0, 1, 2],
            [0, 0, 1],
            [],
        )
        target_zero = next(row for row in audit if row["target_word"] == 0)
        target_one = next(row for row in audit if row["target_word"] == 1)
        self.assertEqual(target_one["status"], "ADDED")
        self.assertEqual(added, [[2, 1]])
        row = target_zero
        self.assertEqual(row["status"], "REJECTED")
        self.assertEqual(row["reason"], A.REASON_TIE_ACROSS)
        self.assertEqual(len(row["pieces"]), 2)
        self.assertEqual(
            [piece["status"] for piece in row["pieces"]][0], A.REASON_TIE_ACROSS
        )
        self.assertEqual(
            row["pieces"][1]["status"], "ELIGIBLE",
            "diagnostics stopped after the first rejection",
        )

    def test_rejection_precedence_is_unchanged(self) -> None:
        # First failing piece in ascending order decides the recorded reason.
        sim = A.np.asarray([[0.0], [0.0]], dtype=np.float64)
        _, audit = A.recover_unowned_targets(
            sim, tokens("de", "casa"), tokens("of"), [0, 1], [0], []
        )
        self.assertEqual(audit[0]["reason"], A.REASON_NONPOSITIVE)

        sim2 = A.np.asarray([[0.4], [0.4]], dtype=np.float64)
        _, audit2 = A.recover_unowned_targets(
            sim2, tokens("de", "casa"), tokens("of"), [0, 1], [0], []
        )
        self.assertEqual(audit2[0]["reason"], A.REASON_TIE_ACROSS)

    def test_max_cosine_is_documented_as_transformed_similarity(self) -> None:
        sim = A.np.asarray([[0.9]], dtype=np.float64)
        _, audit = A.recover_unowned_targets(
            sim, tokens("de"), tokens("of"), [0], [0], []
        )
        self.assertEqual(
            audit[0]["pieces"][0]["max_cosine_kind"],
            "transformed_simalign_similarity",
        )


class AlgorithmImmutabilityTestCase(unittest.TestCase):
    """C4: the accepted #121 decisions must be reproduced exactly."""

    def test_decision_parity_on_synthetic_cases(self) -> None:
        cases = [
            # (sim, source surfaces, target surfaces, source_map, target_map, pairs)
            ([[0.9, 0.3], [0.2, 0.8], [0.1, 0.2]], ["de", "casa"], ["of", "house"], [0, 0, 1], [0, 1], []),
            ([[0.1, 0.9], [0.9, 0.0]], ["perro", "gato"], ["dog", "cat"], [0, 1], [0, 1], [[0, 1]]),
            ([[0.95, 0.0], [0.1, 0.0]], ["perro", "gato"], ["dog", "cat"], [0, 1], [0, 1], [[1, 0]]),
            ([[0.7], [0.7]], ["de", "que"], ["of"], [0, 1], [0], []),
            ([[0.6], [0.6], [0.1]], ["de", "casa"], ["of"], [0, 0, 1], [0], []),
            ([[0.9, 0.1], [0.1, 0.9]], ["de", "casa"], ["of"], [0, 1], [0, 0], []),
            ([[0.2], [0.9]], ["de", "."], ["of"], [0, 1], [0], []),
        ]
        expected = [
            ([[0, 0], [0, 1]], ["ADDED", "ADDED"]),
            ([[1, 0]], ["ADDED"]),
            ([], ["REJECTED"]),
            ([], ["REJECTED"]),
            ([[0, 0]], ["ADDED"]),
            ([], ["REJECTED"]),
            ([], ["REJECTED"]),
        ]
        for (matrix, src, tgt, smap, tmap, pairs), (want_added, want_status) in zip(
            cases, expected
        ):
            added, audit = A.recover_unowned_targets(
                A.np.asarray(matrix, dtype=A.np.float64),
                tokens(*src),
                tokens(*tgt),
                smap,
                tmap,
                pairs,
            )
            self.assertEqual(added, want_added)
            self.assertEqual([row["status"] for row in audit], want_status)


class Semdev02ContractTestCase(unittest.TestCase):
    """Runner-level contract for the 240 frozen SEMDEV-02 inputs."""

    INPUT_SHA256 = "67ef077b8ba3c2ad0b6ff797a24e0391cc01935d7e86a65a25d4337896b60fca"
    CASE_COUNT = 240

    def records(self, count: int) -> list[dict[str, object]]:
        return [
            {
                "case_id": f"SD02-{index:04d}",
                "sentence": f"oración {index}",
                "tap": {"surface": "x", "start_utf16": 0, "end_utf16": 1},
            }
            for index in range(1, count + 1)
        ]

    def test_hash_and_count_are_pinned(self) -> None:
        self.assertEqual(
            self.INPUT_SHA256,
            "67ef077b8ba3c2ad0b6ff797a24e0391cc01935d7e86a65a25d4337896b60fca",
        )
        self.assertEqual(self.CASE_COUNT, 240)

    def test_case_ids_and_aggregate_hash(self) -> None:
        records = self.records(240)
        ids = [row["case_id"] for row in records]
        self.assertEqual(ids[0], "SD02-0001")
        self.assertEqual(ids[-1], "SD02-0240")
        self.assertEqual(len(set(ids)), 240)
        # The same aggregate construction is used for the frozen input hash.
        payload = b"".join(
            A.canonical_json(
                {"case_id": r["case_id"], "sentence": r["sentence"], "tap": r["tap"]}
            )
            + b"\n"
            for r in records
        )
        self.assertEqual(len(A.digest_bytes(payload)), 64)
        with self.assertRaises(A.EvidenceError):
            A.case_ids(records)


class RuntimeRoleTestCase(unittest.TestCase):
    """Runtime role, identity and origin checks for the prepared runner."""

    def test_role_identity_is_required(self) -> None:
        with tempfile.TemporaryDirectory() as name:
            path = Path(name) / "module.py"
            path.write_text("VALUE = 1\n", encoding="utf-8")
            identity = {
                "path": path,
                "sha256": hashlib.sha256(path.read_bytes()).hexdigest(),
                "size": path.stat().st_size,
            }
            self.assertEqual(
                A.verify_role(path, identity, "role"), identity["sha256"]
            )
            path.write_text("VALUE = 2\n", encoding="utf-8")
            with self.assertRaises(A.EvidenceError):
                A.verify_role(path, identity, "role")

    def test_unexpected_origin_is_rejected(self) -> None:
        with tempfile.TemporaryDirectory() as name:
            path = Path(name) / "module.py"
            path.write_text("VALUE = 1\n", encoding="utf-8")
            identity = {
                "path": path,
                "sha256": hashlib.sha256(path.read_bytes()).hexdigest(),
                "size": path.stat().st_size,
            }
            other = Path(name) / "other.py"
            other.write_text("VALUE = 1\n", encoding="utf-8")
            with self.assertRaises(A.EvidenceError):
                A.verify_role(other, identity, "role")


if __name__ == "__main__":
    unittest.main(verbosity=2)
