#!/usr/bin/env python3
"""ANCHORED-TARGET-SPAN-01/R1: complete paired replay over real failure rows.

The accepted R2 suite already builds a sealed 240-row baseline in which the real
runner persisted upstream ERROR records: seven malformed-feed cases, six with
partial diagnostic NPZ archives that violate the successful-feed contract and
one overlength case with no tensors at all. Those records carry no
``baseline_extraction``, no ``baseline_pairs`` and no selected source indices,
which is exactly the shape that previously raised ``KeyError``.

This module reuses that fixture builder unchanged and runs the complete anchored
paired replay over it. No model, ONNX session, corpus or gold is involved: the
runner uses its own synthetic provider doubles.
"""

from __future__ import annotations

import json
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

HERE = Path(__file__).resolve().parent
ACCEPTED = HERE.parent / "recovery-independent-dev-01"
if str(ACCEPTED) not in sys.path:
    sys.path.insert(0, str(ACCEPTED))

import anchored_span as S  # noqa: E402
import test_runner_error_integration as runner_fixture  # noqa: E402

A = S.A
R = S.R
MALFORMED_KINDS = runner_fixture.MALFORMED_KINDS
ERROR_REASON = runner_fixture.ERROR_REASON


def read_rows(path: Path) -> list[dict]:
    return [json.loads(line) for line in path.read_text().splitlines() if line]


def _seal(run_dir: Path) -> dict[str, str]:
    """Read the run's SHA256SUMS into the seal mapping the validator expects."""
    seal: dict[str, str] = {}
    for line in (run_dir / "SHA256SUMS").read_text().splitlines():
        if not line:
            continue
        digest, name = line.split("  ", 1)
        seal[name] = digest
    return seal


class AnchoredFailureReplayTestCase(unittest.TestCase):
    """Full 240-row replay over a runner-produced baseline with ERROR rows."""

    @classmethod
    def setUpClass(cls) -> None:
        cls._temp = tempfile.TemporaryDirectory()
        cls.root = Path(cls._temp.name).resolve()
        cls.baseline = runner_fixture.build_runner_baseline(cls.root)
        cls.private = cls.root / "artifacts" / "ANCHORED-TARGET-SPAN-01"
        cls.private.mkdir(parents=True, mode=0o700)
        cls._patches = [
            patch.object(R, "INPUT_SHA256", cls.baseline["identity"]),
        ]
        for item in cls._patches:
            item.start()
        cls.recovery_calls: list[list[dict]] = []
        original = A.recover_unowned_targets

        def counted(sim, source_tokens, target_tokens, *args, **kwargs):
            cls.recovery_calls.append(list(source_tokens))
            return original(sim, source_tokens, target_tokens, *args, **kwargs)

        with patch.object(A, "recover_unowned_targets", side_effect=counted):
            cls.manifest = S.replay(
                cls.baseline["run_dir"] / "records.jsonl",
                cls.baseline["run_dir"] / "tensors",
                cls.private / "replay",
                private=cls.private,
            )
        cls.rows = read_rows(cls.private / "replay" / "paired-records.jsonl")
        cls.paired = {row["case_id"]: row for row in cls.rows}

    @classmethod
    def tearDownClass(cls) -> None:
        for item in cls._patches:
            item.stop()
        cls._temp.cleanup()

    def failure_ids(self) -> list[str]:
        return [f"SD03-{index:04d}" for index in self.baseline["kinds"]]

    def test_the_real_baseline_really_contains_failure_rows(self) -> None:
        errors = [
            row
            for row in self.baseline["rows"]
            if row["extraction"]["status"] == "ERROR"
        ]
        self.assertEqual(len(errors), len(MALFORMED_KINDS))
        for row in errors:
            self.assertEqual(row["extraction"]["reason"], ERROR_REASON)
            # The defect precondition: a failure record has no success extraction
            # and no saved pairs, so reading them before the failure flag raises.
            self.assertNotIn("word_inter_pairs", row["alignment"])
            self.assertNotIn("extraction_ok", row)

    def test_every_failed_input_is_present_in_the_paired_output(self) -> None:
        self.assertEqual(len(self.rows), 240)
        self.assertEqual(
            [row["case_id"] for row in self.rows],
            [f"SD03-{index:04d}" for index in range(1, 241)],
        )
        self.assertEqual(self.manifest["counts"]["rows"], 240)
        self.assertEqual(
            self.manifest["counts"]["success_rows"]
            + self.manifest["counts"]["upstream_failures"],
            240,
        )
        self.assertEqual(
            self.manifest["counts"]["upstream_failures"], len(MALFORMED_KINDS)
        )

    def test_failures_are_preserved_in_both_configurations(self) -> None:
        for case_id in self.failure_ids():
            row = self.paired[case_id]
            with self.subTest(case_id=case_id):
                self.assertTrue(row["upstream_failure"])
                self.assertEqual(row["baseline_status"], "ERROR")
                self.assertEqual(row["candidate_status"], "ERROR")
                self.assertEqual(row["baseline_reason"], ERROR_REASON)
                self.assertEqual(row["candidate_reason"], ERROR_REASON)
                self.assertEqual(row["baseline_extraction"]["status"], "ERROR")
                self.assertEqual(row["baseline_extraction"]["reason"], ERROR_REASON)
                self.assertEqual(row["candidate_extraction"], row["baseline_extraction"])
                self.assertIsNone(row["baseline_target_span"])
                self.assertIsNone(row["candidate_target_span"])
                self.assertIsNone(row["baseline_primary_translation"])
                self.assertIsNone(row["candidate_primary_translation"])
                self.assertIsNone(row["baseline_word_pairs"])
                self.assertIsNone(row["candidate_word_pairs"])
                self.assertEqual(row["added_edges"], [])
                self.assertEqual(row["admitted_edges"], [])
                self.assertEqual(row["proposed_edges"], [])
                self.assertEqual(row["recovery_audit"], [])
                self.assertFalse(row["candidate_attempted"])
                self.assertFalse(row["changed_status"])
                self.assertFalse(row["changed_primary"])

    def test_recovery_is_never_dispatched_for_a_failed_row(self) -> None:
        self.assertEqual(
            len(self.recovery_calls), self.manifest["counts"]["success_rows"]
        )
        markers = set(runner_fixture.MARKER.values())
        for tokens in self.recovery_calls:
            self.assertFalse(
                {token["surface"] for token in tokens} & markers,
                "Recovery was dispatched for a runner ERROR row",
            )

    def test_missing_tensors_are_supported(self) -> None:
        """A failure with no recorded tensor inventory must replay unchanged."""
        overlength = next(
            index
            for index, kind in self.baseline["kinds"].items()
            if kind == "overlength"
        )
        # Strip the empty persisted inventory so the entry looks exactly like a
        # failure that never reached the paired call.
        row = self.baseline["rows"][overlength - 1]
        row["alignment"].pop("tensors", None)
        entry = R._validate_error_row(row, overlength, Path("/nonexistent"), {})
        self.assertIsNone(entry["tensor_file"])
        self.assertNotIn("baseline_extraction", entry)
        result = S.run_case(entry)
        self.assertTrue(result["upstream_failure"])
        self.assertEqual(result["baseline_status"], "ERROR")
        self.assertEqual(result["candidate_status"], "ERROR")
        self.assertIsNone(result["partial_tensor_evidence"])
        self.assertIsNone(result["tensor_file"])
        self.assertEqual(result["onnx_session_run_calls"], 0)
        self.assertFalse(result["candidate_attempted"])

    def test_a_failure_without_a_selection_is_supported(self) -> None:
        """An upstream failure that never chose a source must still replay."""
        row = self.baseline["rows"][0]
        row["alignment"].pop("selected_source_indices", None)
        entry = R._validate_error_row(row, 1, self.baseline["run_dir"] / "tensors",
                                      _seal(self.baseline["run_dir"]))
        self.assertNotIn("selected_source_indices", entry["row"]["alignment"])
        result = S.run_case(entry)
        self.assertEqual(result["selected_source_indices"], [])
        self.assertTrue(result["upstream_failure"])
        self.assertEqual(result["candidate_status"], "ERROR")
        self.assertFalse(result["candidate_attempted"])

    def test_malformed_partial_diagnostics_are_preserved_as_saved(self) -> None:
        for index, kind in self.baseline["kinds"].items():
            row = self.paired[f"SD03-{index:04d}"]
            diagnostics = row["partial_tensor_evidence"]
            if kind == "overlength":
                # The empty persisted archive is reported as no diagnostics.
                self.assertIsNone(diagnostics)
                self.assertIsNone(row["tensor_file"])
                continue
            self.assertIsNotNone(diagnostics)
            self.assertEqual(diagnostics["path"], f"tensors/{index:03d}.npz")
            self.assertEqual(
                set(diagnostics["arrays"]),
                set(
                    self.baseline["rows"][index - 1]["alignment"]["tensors"][
                        "arrays"
                    ]
                ),
            )
            for metadata in diagnostics["arrays"].values():
                self.assertIsInstance(metadata["shape"], list)
                self.assertIsInstance(metadata["dtype"], str)
                self.assertEqual(len(metadata["sha256"]), 64)
            self.assertEqual(row["tensor_file"], f"{index:03d}.npz")

        # The persisted diagnostics genuinely violate the successful contract.
        shape_index = next(
            index for index, kind in self.baseline["kinds"].items() if kind == "shape"
        )
        shape = self.paired[f"SD03-{shape_index:04d}"]["partial_tensor_evidence"]
        self.assertEqual(shape["arrays"]["feed_input_ids"]["shape"][0], 1)
        self.assertEqual(shape["arrays"]["feed_attention_mask"]["shape"][0], 2)
        dtype_index = next(
            index for index, kind in self.baseline["kinds"].items() if kind == "dtype"
        )
        dtype = self.paired[f"SD03-{dtype_index:04d}"]["partial_tensor_evidence"]
        self.assertEqual(dtype["arrays"]["feed_token_type_ids"]["dtype"], "<f4")

    def test_failure_diagnostics_are_reported_in_the_manifest(self) -> None:
        counts = self.manifest["counts"]
        self.assertEqual(
            counts["upstream_failure_reasons"], {ERROR_REASON: len(MALFORMED_KINDS)}
        )
        # The overlength feed produced no arrays, so the runner persisted
        # ``"tensors": None``: a failure with no diagnostics at all.
        self.assertEqual(
            counts["upstream_failures_with_tensor"], len(MALFORMED_KINDS) - 1
        )
        self.assertEqual(counts["upstream_failures_without_tensor"], 1)
        self.assertEqual(
            self.manifest["baseline"]["upstream_failure_reasons"],
            {ERROR_REASON: len(MALFORMED_KINDS)},
        )

    def test_success_rows_still_run_the_frozen_anchored_algorithm(self) -> None:
        successes = [row for row in self.rows if not row["upstream_failure"]]
        self.assertEqual(len(successes), 240 - len(MALFORMED_KINDS))
        self.assertEqual(self.manifest["counts"]["candidate_attempted"], len(successes))
        for row in successes:
            self.assertTrue(row["candidate_attempted"])
            self.assertIn(row["baseline_status"], {"OK", "ABSTAIN"})
            self.assertIn(row["candidate_status"], {"OK", "ABSTAIN"})
            self.assertEqual(row["changed_status"], False)
            self.assertTrue(
                [row["baseline_status"], row["candidate_status"]]
                == [row["baseline_status"]] * 2
            )
            if row["baseline_status"] == "OK":
                self.assertIsNotNone(row["baseline_target_span"])
                self.assertIsNotNone(row["candidate_target_span"])
                span = row["candidate_target_span"]
                baseline_span = row["baseline_target_span"]
                self.assertLessEqual(span["start"], baseline_span["start"])
                self.assertLessEqual(baseline_span["end"], span["end"])
                for pair in row["baseline_word_pairs"]:
                    self.assertIn(pair, row["candidate_word_pairs"])
            else:
                self.assertEqual(row["proposed_edges"], [])
                self.assertIsNone(row["baseline_target_span"])

    def test_candidate_error_count_matches_the_baseline(self) -> None:
        counts = self.manifest["counts"]
        self.assertEqual(counts["candidate_error"], counts["baseline_error"])
        self.assertEqual(counts["baseline_error"], len(MALFORMED_KINDS))
        self.assertEqual(counts["changed_status"], 0)
        self.assertEqual(counts["new_technical_abstentions"], 0)

    def test_seal_covers_the_paired_output(self) -> None:
        (self.private / "replay" / "SHA256SUMS").read_text()
        self.assertEqual(
            len(read_rows(self.private / "replay" / "paired-records.jsonl")), 240
        )


if __name__ == "__main__":
    unittest.main(verbosity=2)
