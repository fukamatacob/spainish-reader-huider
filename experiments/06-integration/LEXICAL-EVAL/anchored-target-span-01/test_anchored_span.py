#!/usr/bin/env python3
"""Focused tests for ANCHORED-TARGET-SPAN-01.

Every test exercises the real adapter proposal function and the real frozen
extractor. No corpus, model, ONNX session or gold is involved.
"""

from __future__ import annotations

import json
import hashlib
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import numpy as np

import anchored_span as S

A = S.A
core = S.core
R = S.R


# ---------------------------------------------------------------------------
# Fixtures
# ---------------------------------------------------------------------------


def tokens(surfaces: list[str]) -> list[dict[str, object]]:
    """Tokenize-like offsets with single separating spaces."""
    offset = 0
    result: list[dict[str, object]] = []
    for index, surface in enumerate(surfaces):
        start = offset
        offset += len(surface.encode("utf-16-le")) // 2
        result.append(
            {"index": index, "surface": surface, "start_utf16": start, "end_utf16": offset}
        )
        offset += 1
    return result


def text_of(surfaces: list[str]) -> str:
    return " ".join(surfaces)


def sim_matrix(
    source_count: int,
    target_count: int,
    maxima: dict[tuple[int, int], float] | None = None,
    default: float = 0.5,
) -> np.ndarray:
    """Similarity matrix with explicit per-cell maxima."""
    sim = np.full((source_count, target_count), default, dtype=np.float64)
    for (source, target), value in (maxima or {}).items():
        sim[source, target] = value
    return sim


def make_entry(
    *,
    source_surfaces: list[str],
    target_surfaces: list[str],
    baseline_pairs: list[list[int]],
    selected: list[int],
    sim: np.ndarray | None = None,
    case_id: str = "SD02-0001",
    upstream_failure: bool = False,
) -> dict:
    """Build one validated-looking entry using the real extractor."""
    source_tokens = tokens(source_surfaces)
    target_tokens = tokens(target_surfaces)
    mt_text = text_of(target_surfaces)
    baseline = A.extract(
        mt_text, target_tokens, baseline_pairs, len(source_tokens), selected
    )
    if sim is None:
        sim = sim_matrix(len(source_surfaces), len(target_surfaces))
    case = {
        "case_id": case_id,
        "mt_text": mt_text,
        "source_tokens": source_tokens,
        "target_tokens": target_tokens,
        "selected_source_indices": selected,
        "source_map": list(range(len(source_surfaces))),
        "target_map": list(range(len(target_surfaces))),
        "baseline_word_pairs": baseline_pairs,
        "recorded_extraction": baseline,
    }
    row = {
        "case_id": case_id,
        "sentence": text_of(source_surfaces),
        "sentence_sha256": core.sha256_text(text_of(source_surfaces)),
        "tap": {
            "surface": source_surfaces[selected[0]],
            "start_utf16": source_tokens[selected[0]]["start_utf16"],
            "end_utf16": source_tokens[selected[0]]["end_utf16"],
        },
        "input_record_sha256": "0" * 64,
        "model_input_sha256": "0" * 64,
        "input_mode": "tap_only",
        "given_span": None,
        "source_selection": {
            "status": "TAP_ONLY",
            "selected_span": {
                "surface": source_surfaces[selected[0]],
                "start_utf16": source_tokens[selected[0]]["start_utf16"],
                "end_utf16": source_tokens[selected[-1]]["end_utf16"],
            },
            "selected_is_tap": True,
            "tap_token_indices": [selected[0], selected[-1]],
            "candidate_count": 0,
            "candidates": [],
        },
        "alignment": {"selected_source_indices": selected},
    }
    return {
        "case_id": case_id,
        "row": row,
        "case": case,
        "sim": sim,
        "baseline_pairs": baseline_pairs,
        "baseline_links": [],
        "baseline_extraction": baseline,
        "upstream_failure": upstream_failure,
        "tensor_file": None,
    }


def failure_row(
    *,
    case_id: str,
    sentence: str,
    detail: str | None = None,
    tensors: dict | None = None,
    reason: str = "ALIGNMENT_OR_EXTRACTION_ERROR",
) -> dict:
    """A baseline row shaped exactly like a real runner-persisted ERROR record.

    Mirrors ``run_semdev``'s failure branch: the extraction carries only the
    status/reason/target_span/primary_translation keys (plus ``detail`` when the
    runner recorded one); the alignment block carries only
    ``onnx_session_run_calls`` and, when the failure happened after the paired
    call, the partial ``tensors`` inventory. There is no
    ``selected_source_indices``, no MT probe and no tensor file for a failure
    that never reached the paired call.
    """
    extraction = {
        "status": "ERROR",
        "reason": reason,
        "target_span": None,
        "primary_translation": None,
    }
    if detail is not None:
        extraction["detail"] = detail
    alignment: dict = {"onnx_session_run_calls": 1 if tensors is not None else 0}
    if tensors is not None:
        alignment["tensors"] = tensors
    return {
        "case_id": case_id,
        "sentence": sentence,
        "sentence_sha256": core.sha256_text(sentence),
        "tap": {"surface": "limones", "start_utf16": 3, "end_utf16": 10},
        "input_record_sha256": "0" * 64,
        "model_input_sha256": "0" * 64,
        "input_mode": "tap_only",
        "given_span": None,
        "source_selection": {
            "status": "TAP_ONLY",
            "selected_span": {
                "surface": "limones",
                "start_utf16": 3,
                "end_utf16": 10,
            },
            "selected_is_tap": True,
            "tap_token_indices": [1, 1],
            "candidate_count": 0,
            "candidates": [],
        },
        "mt": {
            "status": "OK",
            "mt_text": "Bees love lemons",
            "mt_sha256": core.sha256_text("Bees love lemons"),
            "mt_provenance": "bergamot_probe.translation",
            "probe_line": 1,
            "probe_line_sha256": "c" * 64,
        },
        "alignment": alignment,
        "extraction": extraction,
    }


def component_orders(entry: dict, result: dict) -> list[int]:
    lexical = [
        index
        for index, token in enumerate(entry["case"]["target_tokens"])
        if core.is_lexical(token["surface"])
    ]
    return sorted(lexical.index(token) for token in result["anchored_component"])


# ---------------------------------------------------------------------------
# Algorithm cases
# ---------------------------------------------------------------------------


class NoProposalTestCase(unittest.TestCase):
    def test_nonpositive_evidence_proposes_nothing(self) -> None:
        # Explicit non-positive similarity: every unowned target is rejected, so
        # Recovery proposes no edge at all.
        entry = make_entry(
            source_surfaces=["de", "casa"],
            target_surfaces=["the", "house"],
            baseline_pairs=[[0, 1]],
            selected=[0],
            sim=sim_matrix(2, 2, default=0.0),
        )
        result = S.run_case(entry)
        self.assertEqual(result["proposed_edges"], [])
        self.assertEqual(result["admitted_edges"], [])
        self.assertEqual(result["candidate_word_pairs"], entry["baseline_pairs"])
        self.assertEqual(result["candidate_extraction"], entry["baseline_extraction"])
        self.assertFalse(result["changed_primary"])
        self.assertEqual(result["candidate_status"], "OK")


class AdjacentExtensionTestCase(unittest.TestCase):
    def test_extends_right_by_one_lexical_token(self) -> None:
        entry = make_entry(
            source_surfaces=["de", "casa", "roja"],
            target_surfaces=["the", "house", "now", "later"],
            baseline_pairs=[[0, 1]],
            selected=[0],
            sim=sim_matrix(3, 4, {(0, 2): 0.9}),
        )
        result = S.run_case(entry)
        self.assertEqual(result["proposed_edges"], [[0, 2]])
        self.assertEqual(result["admitted_edges"], [[0, 2]])
        self.assertEqual(result["anchor_target_tokens"], [1])
        self.assertEqual(result["anchored_component"], [1, 2])
        self.assertTrue(result["component_diagnostics"]["extended_right"])
        self.assertFalse(result["component_diagnostics"]["extended_left"])
        self.assertEqual(result["candidate_status"], "OK")
        self.assertEqual(
            result["candidate_target_span"],
            {"surface": "house now", "start": 4, "end": 13},
        )

    def test_extends_left_by_one_lexical_token(self) -> None:
        entry = make_entry(
            source_surfaces=["de", "casa", "roja"],
            target_surfaces=["the", "house", "now"],
            baseline_pairs=[[0, 1]],
            selected=[0],
            sim=sim_matrix(3, 3, {(0, 0): 0.9}),
        )
        result = S.run_case(entry)
        self.assertEqual(result["admitted_edges"], [[0, 0]])
        self.assertEqual(result["anchored_component"], [0, 1])
        self.assertTrue(result["component_diagnostics"]["extended_left"])
        self.assertFalse(result["component_diagnostics"]["extended_right"])
        self.assertEqual(
            result["candidate_target_span"],
            {"surface": "the house", "start": 0, "end": 9},
        )


class MultipleConsecutiveTestCase(unittest.TestCase):
    def test_admits_several_consecutive_lexical_tokens(self) -> None:
        entry = make_entry(
            source_surfaces=["de", "casa", "roja"],
            target_surfaces=["the", "house", "now", "later"],
            baseline_pairs=[[0, 1]],
            selected=[0],
            sim=sim_matrix(3, 4, {(0, 2): 0.9, (0, 3): 0.8}),
        )
        result = S.run_case(entry)
        self.assertEqual(sorted(result["proposed_edges"]), [[0, 2], [0, 3]])
        self.assertEqual(sorted(result["admitted_edges"]), [[0, 2], [0, 3]])
        self.assertEqual(result["anchored_component"], [1, 2, 3])
        self.assertEqual(
            result["candidate_target_span"],
            {"surface": "house now later", "start": 4, "end": 19},
        )
        self.assertEqual(result["candidate_status"], "OK")


class DisconnectedComponentTestCase(unittest.TestCase):
    def test_disconnected_proposed_component_is_rejected(self) -> None:
        # Baseline retains lexical token 1; proposal at 3 with token 2 unsupported
        # is a disconnected component and must not be admitted.
        entry = make_entry(
            source_surfaces=["de", "casa", "roja"],
            target_surfaces=["the", "house", "gap", "later"],
            baseline_pairs=[[0, 1]],
            selected=[0],
            sim=sim_matrix(3, 4, {(0, 3): 0.9}),
        )
        result = S.run_case(entry)
        self.assertEqual(result["proposed_edges"], [[0, 3]])
        self.assertEqual(result["admitted_edges"], [])
        self.assertEqual(result["anchored_component"], [1])
        self.assertEqual(
            result["rejected_proposals"],
            [{"edge": [0, 3], "reason": S.REASON_OUTSIDE_COMPONENT}],
        )
        self.assertEqual(result["candidate_extraction"], entry["baseline_extraction"])
        self.assertEqual(result["candidate_status"], "OK")

    def test_disconnected_component_after_one_admitted_token(self) -> None:
        # 2 is contiguous and admitted; 4 is separated by unsupported 3.
        entry = make_entry(
            source_surfaces=["de", "casa", "roja"],
            target_surfaces=["the", "house", "now", "gap", "later"],
            baseline_pairs=[[0, 1]],
            selected=[0],
            sim=sim_matrix(3, 5, {(0, 2): 0.9, (0, 4): 0.85}),
        )
        result = S.run_case(entry)
        self.assertEqual(result["admitted_edges"], [[0, 2]])
        self.assertEqual(result["anchored_component"], [1, 2])
        self.assertEqual(
            result["rejected_proposals"],
            [{"edge": [0, 4], "reason": S.REASON_OUTSIDE_COMPONENT}],
        )
        self.assertEqual(result["candidate_target_span"]["surface"], "house now")


class MissingIntermediateLexicalTokenTestCase(unittest.TestCase):
    def test_no_supported_edge_jumps_a_missing_lexical_token(self) -> None:
        entry = make_entry(
            source_surfaces=["de", "casa", "roja"],
            target_surfaces=["the", "house", "now", "gap", "later"],
            baseline_pairs=[[0, 2]],
            selected=[0],
            sim=sim_matrix(3, 5, {(0, 4): 0.9}),
        )
        result = S.run_case(entry)
        # Anchor is lexical token 2; proposal at 4 cannot cross unsupported 3.
        self.assertEqual(result["anchor_target_tokens"], [2])
        self.assertEqual(result["admitted_edges"], [])
        self.assertEqual(result["candidate_target_span"]["surface"], "now")
        self.assertEqual(result["candidate_status"], "OK")

    def test_component_is_consecutive_in_lexical_order(self) -> None:
        entry = make_entry(
            source_surfaces=["de", "casa", "roja"],
            target_surfaces=["a", "b", "c", "d", "e"],
            baseline_pairs=[[0, 2]],
            selected=[0],
            sim=sim_matrix(
                3, 5, {(0, 1): 0.9, (0, 3): 0.8}, default=0.0
            ),
        )
        result = S.run_case(entry)
        orders = component_orders(entry, result)
        self.assertEqual(orders, list(range(orders[0], orders[-1] + 1)))
        self.assertEqual(result["anchored_component"], [1, 2, 3])
        self.assertEqual(result["admitted_edges"], [[0, 1], [0, 3]])


class PunctuationGapTestCase(unittest.TestCase):
    def _entry_with_punctuation(self) -> dict:
        """Target text "the house, dog" tokenized by the real frozen tokenizer."""
        target_text = "the house, dog"
        target_tokens = core.tokenize(target_text)
        source_tokens = tokens(["de", "casa", "roja"])
        baseline = A.extract(
            target_text, target_tokens, [[0, 1]], len(source_tokens), [0]
        )
        self.assertEqual(baseline["status"], "OK")
        row = {
            "case_id": "SD02-0001",
            "sentence": "de casa roja",
            "sentence_sha256": core.sha256_text("de casa roja"),
            "tap": {
                "surface": "de",
                "start_utf16": source_tokens[0]["start_utf16"],
                "end_utf16": source_tokens[0]["end_utf16"],
            },
            "input_record_sha256": "0" * 64,
            "model_input_sha256": "0" * 64,
            "input_mode": "tap_only",
            "given_span": None,
            "source_selection": {
                "status": "TAP_ONLY",
                "selected_span": {
                    "surface": "de",
                    "start_utf16": source_tokens[0]["start_utf16"],
                    "end_utf16": source_tokens[0]["end_utf16"],
                },
                "selected_is_tap": True,
                "tap_token_indices": [0, 0],
                "candidate_count": 0,
                "candidates": [],
            },
            "alignment": {"selected_source_indices": [0]},
        }
        return {
            "case_id": "SD02-0001",
            "row": row,
            "case": {
                "case_id": "SD02-0001",
                "mt_text": target_text,
                "source_tokens": source_tokens,
                "target_tokens": target_tokens,
                "selected_source_indices": [0],
                "source_map": [0, 1, 2],
                "target_map": list(range(len(target_tokens))),
                "baseline_word_pairs": [[0, 1]],
                "recorded_extraction": baseline,
            },
            "sim": sim_matrix(
                len(source_tokens),
                len(target_tokens),
                {(0, 0): 0.9, (0, 3): 0.85},
                default=0.0,
            ),
            "baseline_pairs": [[0, 1]],
            "baseline_links": [],
            "baseline_extraction": baseline,
            "upstream_failure": False,
            "tensor_file": None,
        }

    def test_punctuation_is_not_a_lexical_gap(self) -> None:
        # "the house, dog": the comma sits between two supported lexical tokens
        # and must not break the anchored component.
        entry = self._entry_with_punctuation()
        surfaces = [token["surface"] for token in entry["case"]["target_tokens"]]
        self.assertEqual(surfaces, ["the", "house", ",", "dog"])
        result = S.run_case(entry)
        self.assertEqual(sorted(result["admitted_edges"]), [[0, 0], [0, 3]])
        self.assertEqual(result["anchored_component"], [0, 1, 3])
        self.assertEqual(result["candidate_status"], "OK")
        self.assertIsNone(result["candidate_extraction"]["abstention_reason"])
        span = result["candidate_target_span"]
        self.assertEqual(span["surface"], "the house, dog")
        # Only linked targets are retained; the comma at 2 stays inside the span
        # because the extractor rejects *lexical* gaps only, and punctuation is
        # not a lexical gap.
        self.assertEqual(
            result["candidate_extraction"]["retained_target_indices"], [0, 1, 3]
        )
        self.assertEqual(
            result["candidate_extraction"]["linked_target_indices"], [0, 1, 3]
        )
        self.assertIn(2, range(span["start"], span["end"]))
        self.assertIsNone(result["candidate_extraction"]["abstention_reason"])

    def test_trailing_punctuation_does_not_block_extension(self) -> None:
        entry = make_entry(
            source_surfaces=["de", "casa"],
            target_surfaces=["house", ".", "now"],
            baseline_pairs=[[0, 0]],
            selected=[0],
            sim=sim_matrix(2, 3, {(0, 2): 0.9}),
        )
        result = S.run_case(entry)
        self.assertEqual(result["admitted_edges"], [[0, 2]])
        self.assertEqual(result["candidate_status"], "OK")
        self.assertIsNone(result["candidate_extraction"]["abstention_reason"])


class UnselectedSourceTestCase(unittest.TestCase):
    def test_proposal_from_unselected_source_word_is_rejected(self) -> None:
        # Source 0 is selected; the proposal owner is source 1.
        entry = make_entry(
            source_surfaces=["de", "casa", "roja"],
            target_surfaces=["the", "house", "now"],
            baseline_pairs=[[0, 1]],
            selected=[0],
            sim=sim_matrix(3, 3, {(1, 0): 0.9, (1, 2): 0.85}),
        )
        result = S.run_case(entry)
        self.assertEqual(result["proposed_edges"], [[1, 0], [1, 2]])
        self.assertEqual(result["admitted_edges"], [])
        self.assertEqual(
            result["rejected_proposals"],
            [
                {"edge": [1, 0], "reason": S.REASON_UNSELECTED_SOURCE},
                {"edge": [1, 2], "reason": S.REASON_UNSELECTED_SOURCE},
            ],
        )
        self.assertEqual(result["candidate_extraction"], entry["baseline_extraction"])

    def test_mixed_selection_keeps_only_selected_owner(self) -> None:
        entry = make_entry(
            source_surfaces=["de", "casa", "roja"],
            target_surfaces=["the", "house", "now", "later"],
            baseline_pairs=[[0, 1]],
            selected=[0, 1],
            sim=sim_matrix(3, 4, {(1, 0): 0.9}),
        )
        result = S.run_case(entry)
        self.assertEqual(result["admitted_edges"], [[1, 0]])
        self.assertEqual(result["anchored_component"], [0, 1])


class OriginalEdgePreservationTestCase(unittest.TestCase):
    def test_every_original_edge_is_preserved(self) -> None:
        baseline_pairs = [[0, 1], [1, 0], [2, 3]]
        entry = make_entry(
            source_surfaces=["de", "casa", "roja", "muy"],
            target_surfaces=["the", "house", "now", "later"],
            baseline_pairs=baseline_pairs,
            selected=[0, 1],
            sim=sim_matrix(4, 4, {(0, 2): 0.9}),
        )
        result = S.run_case(entry)
        merged = {tuple(pair) for pair in result["candidate_word_pairs"]}
        for pair in baseline_pairs:
            self.assertIn(tuple(pair), merged)
        self.assertEqual(
            merged - {tuple(pair) for pair in baseline_pairs},
            {tuple(edge) for edge in result["admitted_edges"]},
        )

    def test_candidate_pairs_rejects_impossible_drop(self) -> None:
        with patch.object(S, "_require", wraps=S._require):
            merged = S.candidate_pairs([[0, 1], [2, 3]], [])
            self.assertEqual(merged, [[0, 1], [2, 3]])
        with self.assertRaises(S.AnchoredError):
            S.candidate_pairs([[0, 1]], [[0, 2], [0, 2]])

    def test_no_owned_target_is_reassigned(self) -> None:
        entry = make_entry(
            source_surfaces=["de", "casa", "roja"],
            target_surfaces=["the", "house", "now"],
            baseline_pairs=[[0, 1]],
            selected=[0],
            sim=sim_matrix(3, 3, {(0, 0): 0.9, (0, 2): 0.85}),
        )
        result = S.run_case(entry)
        owned = {target for _, target in entry["baseline_pairs"]}
        for source, target in result["admitted_edges"]:
            self.assertNotIn(target, owned)
            self.assertIsNone(
                [
                    pair
                    for pair in result["candidate_word_pairs"]
                    if pair == [source, target] and pair in entry["baseline_pairs"]
                ]
                or None,
                "an admitted edge reused an owned target",
            )


class UnchangedAbstainAndErrorTestCase(unittest.TestCase):
    def test_baseline_abstain_is_unchanged_and_not_attempted(self) -> None:
        entry = make_entry(
            source_surfaces=["de", "casa"],
            target_surfaces=["the", "house"],
            baseline_pairs=[],  # nothing linked -> ABSTAIN
            selected=[0],
        )
        self.assertEqual(entry["baseline_extraction"]["status"], "ABSTAIN")
        result = S.run_case(entry)
        self.assertFalse(result["candidate_attempted"])
        self.assertEqual(result["baseline_status"], "ABSTAIN")
        self.assertEqual(result["candidate_status"], "ABSTAIN")
        self.assertEqual(result["proposed_edges"], [])
        self.assertEqual(result["admitted_edges"], [])
        self.assertEqual(result["candidate_extraction"], entry["baseline_extraction"])
        self.assertFalse(result["changed_status"])
        self.assertFalse(result["changed_primary"])

    def test_upstream_failure_row_is_preserved(self) -> None:
        """A real R2 failure entry has no baseline_extraction or baseline_pairs."""
        row = failure_row(case_id="SD02-0007", sentence="🐝 limones lejos")
        entry = R._validate_error_row(row, 7, Path("/nonexistent"), {})
        # The real contract, asserted rather than assumed.
        self.assertTrue(entry["upstream_failure"])
        self.assertNotIn("baseline_extraction", entry)
        self.assertNotIn("baseline_pairs", entry)
        self.assertNotIn("case", entry)
        self.assertNotIn("sim", entry)
        self.assertNotIn("selected_source_indices", entry["row"]["alignment"])

        result = S.run_case(entry)
        self.assertTrue(result["upstream_failure"])
        self.assertEqual(result["baseline_status"], "ERROR")
        self.assertEqual(result["candidate_status"], "ERROR")
        self.assertEqual(result["baseline_reason"], "ALIGNMENT_OR_EXTRACTION_ERROR")
        self.assertEqual(result["candidate_reason"], "ALIGNMENT_OR_EXTRACTION_ERROR")
        self.assertEqual(
            result["baseline_extraction"],
            {
                "status": "ERROR",
                "reason": "ALIGNMENT_OR_EXTRACTION_ERROR",
                "target_span": None,
                "primary_translation": None,
            },
        )
        self.assertEqual(result["candidate_extraction"], result["baseline_extraction"])
        self.assertIsNone(result["baseline_target_span"])
        self.assertIsNone(result["candidate_target_span"])
        self.assertIsNone(result["baseline_word_pairs"])
        self.assertIsNone(result["candidate_word_pairs"])
        self.assertEqual(result["selected_source_indices"], [])
        self.assertEqual(result["proposed_edges"], [])
        self.assertEqual(result["admitted_edges"], [])
        self.assertFalse(result["candidate_attempted"])
        self.assertFalse(result["changed_status"])
        self.assertFalse(result["changed_primary"])

    def test_upstream_failure_never_dispatches_recovery(self) -> None:
        row = failure_row(case_id="SD02-0008", sentence="🐝 limones lejos")
        entry = R._validate_error_row(row, 8, Path("/nonexistent"), {})
        with patch.object(
            A, "recover_unowned_targets", side_effect=AssertionError("Recovery ran")
        ):
            result = S.run_case(entry)
        self.assertEqual(result["recovery_audit"], [])

    def test_failure_with_detail_preserves_the_detail_string(self) -> None:
        row = failure_row(
            case_id="SD02-0009",
            sentence="🐝 limones lejos",
            detail="attention mask out of range",
        )
        entry = R._validate_error_row(row, 9, Path("/nonexistent"), {})
        result = S.run_case(entry)
        self.assertEqual(
            result["baseline_extraction"]["detail"], "attention mask out of range"
        )
        self.assertEqual(result["candidate_extraction"]["detail"], result["baseline_extraction"]["detail"])

    def test_failure_with_partial_tensor_diagnostics_is_preserved(self) -> None:
        with tempfile.TemporaryDirectory() as name:
            root = Path(name).resolve()
            tensors_dir = root / "tensors"
            tensors_dir.mkdir()
            path = tensors_dir / "010.npz"
            # A genuinely malformed partial feed: mismatched batch shapes and a
            # float token_type_ids. The successful-feed contract would reject it;
            # an ERROR row must still replay it as recorded diagnostics.
            np.savez(
                path,
                feed_input_ids=np.zeros((1, 5), dtype=np.int64),
                feed_attention_mask=np.zeros((2, 5), dtype=np.int64),
                feed_token_type_ids=np.zeros((2, 5), dtype=np.float32),
            )
            arrays = {}
            with np.load(path, allow_pickle=False) as loaded:
                for array_name in loaded.files:
                    array = loaded[array_name]
                    arrays[array_name] = {
                        "shape": list(array.shape),
                        "dtype": array.dtype.str,
                        "sha256": hashlib.sha256(array.tobytes()).hexdigest(),
                    }
            sealed = R.sha256_file(path)
            row = failure_row(
                case_id="SD02-0010",
                sentence="🐝 limones lejos",
                tensors={
                    "path": "tensors/010.npz",
                    "sha256": sealed,
                    "arrays": arrays,
                },
            )
            entry = R._validate_error_row(
                row, 10, tensors_dir, {"tensors/010.npz": sealed}
            )
            self.assertEqual(entry["tensor_file"], "010.npz")
            result = S.run_case(entry)
            diagnostics = result["partial_tensor_evidence"]
            self.assertEqual(diagnostics["path"], "tensors/010.npz")
            self.assertEqual(diagnostics["sha256"], sealed)
            self.assertEqual(
                set(diagnostics["arrays"]), set(arrays)
            )
            self.assertEqual(diagnostics["arrays"]["feed_input_ids"]["shape"], [1, 5])
            self.assertEqual(
                diagnostics["arrays"]["feed_attention_mask"]["shape"], [2, 5]
            )
            self.assertEqual(
                diagnostics["arrays"]["feed_token_type_ids"]["dtype"], "<f4"
            )
            self.assertEqual(result["tensor_file"], "010.npz")
            self.assertEqual(result["onnx_session_run_calls"], 1)
            self.assertFalse(result["candidate_attempted"])

    def test_failure_without_tensors_reports_no_diagnostics(self) -> None:
        row = failure_row(case_id="SD02-0011", sentence="🐝 limones lejos")
        entry = R._validate_error_row(row, 11, Path("/nonexistent"), {})
        self.assertIsNone(entry["tensor_file"])
        result = S.run_case(entry)
        self.assertIsNone(result["partial_tensor_evidence"])
        self.assertIsNone(result["tensor_file"])
        self.assertFalse(result["candidate_attempted"])

    def test_success_row_without_selection_is_rejected(self) -> None:
        entry = make_entry(
            source_surfaces=["de", "casa"],
            target_surfaces=["the", "house"],
            baseline_pairs=[[0, 0]],
            selected=[0],
        )
        entry["case"].pop("selected_source_indices")
        entry["row"]["alignment"].pop("selected_source_indices")
        with self.assertRaisesRegex(S.AnchoredError, "no selected source indices"):
            S.run_case(entry)


class Utf16ExtractionTestCase(unittest.TestCase):
    def test_exact_utf16_offsets_across_a_supplementary_character(self) -> None:
        # Target "buy 🐝 now": the emoji is non-lexical and supplies no anchor, so
        # the lexical tokens are "buy" and "now". Extending the anchor "now"
        # leftwards onto "buy" proves offsets stay exact around a surrogate pair.
        target_text = "buy 🐝 now"
        target_tokens = core.tokenize(target_text)
        self.assertEqual(
            [token["surface"] for token in target_tokens], ["buy", "🐝", "now"]
        )
        source_tokens = tokens(["de", "casa", "roja"])
        baseline = A.extract(target_text, target_tokens, [[0, 2]], 3, [0])
        self.assertEqual(baseline["status"], "OK")
        entry = {
            "case_id": "SD02-0001",
            "row": {
                "case_id": "SD02-0001",
                "sentence": "de casa roja",
                "sentence_sha256": core.sha256_text("de casa roja"),
                "tap": {
                    "surface": "de",
                    "start_utf16": source_tokens[0]["start_utf16"],
                    "end_utf16": source_tokens[0]["end_utf16"],
                },
                "input_record_sha256": "0" * 64,
                "model_input_sha256": "0" * 64,
                "input_mode": "tap_only",
                "given_span": None,
                "source_selection": {
                    "status": "TAP_ONLY",
                    "selected_span": {
                        "surface": "de",
                        "start_utf16": source_tokens[0]["start_utf16"],
                        "end_utf16": source_tokens[0]["end_utf16"],
                    },
                    "selected_is_tap": True,
                    "tap_token_indices": [0, 0],
                    "candidate_count": 0,
                    "candidates": [],
                },
                "alignment": {"selected_source_indices": [0]},
            },
            "case": {
                "case_id": "SD02-0001",
                "mt_text": target_text,
                "source_tokens": source_tokens,
                "target_tokens": target_tokens,
                "selected_source_indices": [0],
                "source_map": [0, 1, 2],
                "target_map": list(range(len(target_tokens))),
                "baseline_word_pairs": [[0, 2]],
                "recorded_extraction": baseline,
            },
            "sim": sim_matrix(3, 3, {(0, 0): 0.9}, default=0.0),
            "baseline_pairs": [[0, 2]],
            "baseline_links": [],
            "baseline_extraction": baseline,
            "upstream_failure": False,
            "tensor_file": None,
        }
        result = S.run_case(entry)
        self.assertEqual(result["admitted_edges"], [[0, 0]])
        span = result["candidate_target_span"]
        # "buy" [0,3), space [3,4), bee [4,6), space [6,7), "now" [7,10).
        self.assertEqual(span, {"surface": "buy 🐝 now", "start": 0, "end": 10})
        self.assertEqual(
            core.utf16_slice(target_text, span["start"], span["end"]),
            span["surface"],
        )
        self.assertEqual(result["candidate_extraction"]["target_span"], span)

    def test_baseline_and_candidate_offsets_are_self_consistent(self) -> None:
        entry = make_entry(
            source_surfaces=["de", "casa", "roja"],
            target_surfaces=["the", "house", "🪴", "now"],
            baseline_pairs=[[0, 1]],
            selected=[0],
            sim=sim_matrix(3, 4, {(0, 3): 0.9}),
        )
        result = S.run_case(entry)
        mt = entry["case"]["mt_text"]
        for span in (result["baseline_target_span"], result["candidate_target_span"]):
            self.assertEqual(
                core.utf16_slice(mt, span["start"], span["end"]), span["surface"]
            )
        self.assertLessEqual(
            result["candidate_target_span"]["start"],
            result["baseline_target_span"]["start"],
        )
        self.assertGreaterEqual(
            result["candidate_target_span"]["end"],
            result["baseline_target_span"]["end"],
        )


class ZeroNewAbstentionsTestCase(unittest.TestCase):
    def test_all_ok_fixtures_stay_ok(self) -> None:
        fixtures = [
            dict(source_surfaces=["de", "casa"], target_surfaces=["the", "house"],
                 baseline_pairs=[[0, 1]], selected=[0]),
            dict(source_surfaces=["de", "casa"], target_surfaces=["the", "house", "now"],
                 baseline_pairs=[[0, 1]], selected=[0],
                 sim=lambda: sim_matrix(2, 3, {(0, 2): 0.9})),
            dict(source_surfaces=["de", "casa"], target_surfaces=["the", "house"],
                 baseline_pairs=[[0, 1]], selected=[0],
                 sim=lambda: sim_matrix(2, 2, {(0, 0): 0.9})),
            dict(source_surfaces=["de", "casa"], target_surfaces=["the", "house", ",", "dog"],
                 baseline_pairs=[[0, 1]], selected=[0],
                 sim=lambda: sim_matrix(2, 4, {(0, 0): 0.9, (0, 3): 0.8})),
        ]
        for index, fixture in enumerate(fixtures):
            with self.subTest(index=index):
                sim = fixture.pop("sim", None)
                entry = make_entry(sim=sim() if callable(sim) else sim, **fixture)
                result = S.run_case(entry)
                self.assertEqual(result["baseline_status"], "OK")
                self.assertEqual(result["candidate_status"], "OK")
                self.assertIsNone(result["candidate_extraction"]["abstention_reason"])
                self.assertIsNotNone(result["candidate_target_span"])


class InvariantViolationTestCase(unittest.TestCase):
    def test_ok_to_non_ok_is_a_blocker_not_a_fallback(self) -> None:
        entry = make_entry(
            source_surfaces=["de", "casa"],
            target_surfaces=["the", "house", "now"],
            baseline_pairs=[[0, 1]],
            selected=[0],
            sim=sim_matrix(2, 3, {(0, 2): 0.9}),
        )
        abstained = {
            "status": "ABSTAIN",
            "abstention_reason": "DISCONTIGUOUS_TARGET_ALIGNMENT",
            "target_span": None,
            "primary_translation": None,
            "linked_target_indices": [],
            "linked_target_surfaces": [],
            "trimmed_leading_punctuation_indices": [],
            "trimmed_trailing_punctuation_indices": [],
            "retained_target_indices": [],
            "retained_target_surfaces": [],
        }
        with patch.object(S.A, "extract", return_value=abstained):
            with self.assertRaises(S.InvariantViolation) as caught:
                S.run_case(entry)
        self.assertIn("OK baseline became ABSTAIN", str(caught.exception))


# ---------------------------------------------------------------------------
# Replay contract (reuses the accepted R2 baseline gate)
# ---------------------------------------------------------------------------


class ReplayContractTestCase(unittest.TestCase):
    def test_missing_baseline_is_rejected(self) -> None:
        with tempfile.TemporaryDirectory() as name:
            root = Path(name).resolve()
            private = root / "artifacts" / "ANCHORED-TARGET-SPAN-01"
            private.mkdir(parents=True)
            with self.assertRaises(S.AnchoredError):
                S.replay(
                    root / "missing" / "records.jsonl",
                    root / "missing" / "tensors",
                    private / "out",
                    private=private,
                )
            self.assertFalse((private / "out").exists())

    def test_existing_output_is_not_overwritten(self) -> None:
        with tempfile.TemporaryDirectory() as name:
            root = Path(name).resolve()
            private = root / "artifacts" / "ANCHORED-TARGET-SPAN-01"
            private.mkdir(parents=True)
            existing = private / "out"
            existing.mkdir()
            preserved = existing / "kept.txt"
            preserved.write_text("kept", encoding="utf-8")
            with self.assertRaisesRegex(S.AnchoredError, "output already exists"):
                S.replay(
                    root / "records.jsonl",
                    root / "tensors",
                    existing,
                    private=private,
                )
            self.assertEqual(preserved.read_text(encoding="utf-8"), "kept")

    def test_output_must_be_a_direct_child_of_the_private_root(self) -> None:
        with tempfile.TemporaryDirectory() as name:
            root = Path(name).resolve()
            private = root / "artifacts" / "ANCHORED-TARGET-SPAN-01"
            private.mkdir(parents=True)
            with self.assertRaisesRegex(S.AnchoredError, "direct child"):
                S.replay(
                    root / "records.jsonl",
                    root / "tensors",
                    private / "nested" / "out",
                    private=private,
                )

    def test_accepted_replay_module_is_the_designated_source(self) -> None:
        self.assertEqual(
            S.R.__file__, str(S.RECOVERY_DIR / "replay_candidate.py")
        )
        self.assertEqual(S.A.__file__, str(S.RECOVERY_DIR.parent / "semdev-unowned-target-recovery-01" / "adapter.py"))
        self.assertEqual(S.core.__file__, str(S.A.EXTRACTOR_PATH))
        self.assertEqual(S.R.ADAPTER_MODULE_NAME, "recovery_independent_stage_d_adapter")

    def test_pinned_constants(self) -> None:
        self.assertEqual(S.EXPECTED_CASES, 240)
        self.assertEqual(S.INPUT_SHA256, "67ef077b8ba3c2ad0b6ff797a24e0391cc01935d7e86a65a25d4337896b60fca")
        self.assertEqual(S.CASE_ID_PREFIX, "SD02-")


if __name__ == "__main__":
    unittest.main(verbosity=2)
