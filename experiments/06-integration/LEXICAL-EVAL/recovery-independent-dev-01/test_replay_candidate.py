#!/usr/bin/env python3
"""Synthetic tests for the Stage D paired runner.

No corpus, no model, no ONNX, no real SEMDEV-02 input. Every test drives the
actual runner and adapter code paths with hand-built synthetic records and
temporary directories.
"""

from __future__ import annotations

import json
import sys
import tempfile
import unittest
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "semdev-unowned-target-recovery-01"))

import adapter as A  # noqa: E402
import replay_candidate as R  # noqa: E402


def canonical_tempdir() -> Path:
    return Path(tempfile.mkdtemp()).resolve()


def write_jsonl(path: Path, rows: list[dict]) -> None:
    path.write_bytes(
        b"".join(
            json.dumps(row, ensure_ascii=False, sort_keys=True).encode("utf-8") + b"\n"
            for row in rows
        )
    )


def fake_vectors(hidden: int = A.HIDDEN_SIZE) -> tuple[np.ndarray, np.ndarray]:
    source = np.zeros((2, hidden), dtype=np.float32)
    target = np.zeros((2, hidden), dtype=np.float32)
    source[0, 0] = 1.0
    source[1, 1] = 1.0
    target[0, 0] = 1.0
    target[1, 0] = 1.0
    return source, target


class BaselineGateTestCase(unittest.TestCase):
    def rows(self, count: int = R.EXPECTED_CASES) -> list[dict]:
        return [
            {"case_id": f"SD02-{index:04d}", "extraction": {"status": "OK"}}
            for index in range(1, count + 1)
        ]

    def test_complete_baseline_passes(self) -> None:
        complete, problems = R.baseline_is_complete(self.rows())
        self.assertTrue(complete)
        self.assertEqual(problems, [])

    def test_missing_or_bad_status_fails(self) -> None:
        rows = self.rows()
        rows[3] = {"case_id": "SD02-0004"}
        complete, problems = R.baseline_is_complete(rows)
        self.assertFalse(complete)
        self.assertTrue(problems)

        rows = self.rows()
        rows[5]["extraction"] = {"status": "UNKNOWN"}
        complete, problems = R.baseline_is_complete(rows)
        self.assertFalse(complete)

    def test_upstream_error_is_a_valid_accounted_status(self) -> None:
        rows = self.rows()
        rows[7]["extraction"] = {"status": "ERROR"}
        complete, problems = R.baseline_is_complete(rows)
        self.assertTrue(complete)
        self.assertEqual(problems, [])

    def test_candidate_is_refused_before_complete_baseline(self) -> None:
        root = canonical_tempdir()
        rows = self.rows(12)
        write_jsonl(root / "records.jsonl", rows)
        (root / "tensors").mkdir()
        with self.assertRaises(R.ReplayError) as caught:
            R.replay(root / "records.jsonl", root / "tensors", root / "out")
        self.assertIn("baseline", str(caught.exception))
        self.assertFalse((root / "out").exists(), "output created before the gate")

    def test_duplicate_or_out_of_sequence_ids_are_rejected(self) -> None:
        root = canonical_tempdir()
        rows = self.rows(3)
        rows[1]["case_id"] = "SD02-0001"
        write_jsonl(root / "records.jsonl", rows)
        (root / "tensors").mkdir()
        with self.assertRaises(R.ReplayError):
            R.load_baseline(root / "records.jsonl", root / "tensors")


class OutputContractTestCase(unittest.TestCase):
    def test_existing_output_is_rejected(self) -> None:
        root = canonical_tempdir()
        existing = root / "out"
        existing.mkdir()
        with self.assertRaises(R.ReplayError):
            R.require_output_free(existing)

    def test_replay_refuses_a_provider(self) -> None:
        root = canonical_tempdir()
        (root / "tensors").mkdir()
        write_jsonl(root / "records.jsonl", [])
        with self.assertRaises(R.ReplayError) as caught:
            R.replay(root / "records.jsonl", root / "tensors", root / "out", provider=object())
        self.assertIn("provider", str(caught.exception))


class UpstreamFailureTestCase(unittest.TestCase):
    def test_upstream_failure_is_preserved_not_dispatched(self) -> None:
        row = {"case_id": "SD02-0001", "extraction": {"status": "ERROR"}}
        result = R.process_case(row, Path("/nonexistent"))
        self.assertTrue(result["upstream_failure"])
        self.assertEqual(result["baseline_status"], "ERROR")
        self.assertEqual(result["candidate_status"], "ERROR")
        self.assertFalse(result["changed_status"])
        self.assertEqual(result["added_edges"], [])

    def test_upstream_failure_needs_no_tensor_file(self) -> None:
        # process_case must not touch the tensor directory for a failure row.
        row = {"case_id": "SD02-0002", "extraction": {"status": "ERROR"}}
        R.process_case(row, canonical_tempdir())


class Semdev02IdentityTestCase(unittest.TestCase):
    def test_pinned_identity_constants(self) -> None:
        self.assertEqual(R.EXPECTED_CASES, 240)
        self.assertEqual(R.CASE_ID_PREFIX, "SD02-")
        self.assertEqual(
            R.INPUT_SHA256,
            "67ef077b8ba3c2ad0b6ff797a24e0391cc01935d7e86a65a25d4337896b60fca",
        )

    def test_runner_rejects_foreign_case_namespace(self) -> None:
        root = canonical_tempdir()
        rows = [
            {"case_id": f"SD01-{index:04d}", "extraction": {"status": "OK"}}
            for index in range(1, R.EXPECTED_CASES + 1)
        ]
        write_jsonl(root / "records.jsonl", rows)
        (root / "tensors").mkdir()
        with self.assertRaises(R.ReplayError):
            R.load_baseline(root / "records.jsonl", root / "tensors")


class SharedInputContractTestCase(unittest.TestCase):
    """Baseline and candidate must share one input contract and one vector set."""

    def test_both_configurations_use_the_same_selected_indices(self) -> None:
        import inspect

        source = inspect.getsource(R.process_case)
        # Both extractions are given the identical frozen source selection.
        self.assertEqual(
            source.count("case[\"selected_source_indices\"],"),
            2,
            "each configuration must pass the same selected source indices",
        )
        # Candidate pairs are built from the baseline pairs plus recovered edges.
        self.assertIn("A.candidate_pairs(baseline_pairs, added)", source)
        # The unchanged extractor is used for both configurations.
        self.assertEqual(source.count("A.extract("), 2)

    def test_adapter_extract_is_the_frozen_extractor_path(self) -> None:
        import inspect

        source = inspect.getsource(A.extract)
        self.assertIn("core.extract_target_span", source)


class RecoveryParityTestCase(unittest.TestCase):
    def test_adapter_decisions_are_unchanged(self) -> None:
        # Source word 0 owns both unowned targets by reverse maximum.
        sim = np.asarray([[0.9, 0.8], [0.2, 0.1]], dtype=np.float64)
        added, audit = A.recover_unowned_targets(
            sim,
            [
                {"index": 0, "surface": "de", "start_utf16": 0, "end_utf16": 2},
                {"index": 1, "surface": "casa", "start_utf16": 3, "end_utf16": 7},
            ],
            [
                {"index": 0, "surface": "of", "start_utf16": 0, "end_utf16": 2},
                {"index": 1, "surface": "house", "start_utf16": 3, "end_utf16": 8},
            ],
            [0, 1],
            [0, 1],
            [],
        )
        self.assertEqual(added, [[0, 0], [0, 1]])
        self.assertEqual([row["status"] for row in audit], ["ADDED", "ADDED"])

    def test_original_pairs_are_preserved(self) -> None:
        original = [[2, 3], [0, 1]]
        merged = A.candidate_pairs(original, [[1, 0]])
        self.assertTrue(all(pair in merged for pair in original))
        self.assertIn([1, 0], merged)


if __name__ == "__main__":
    unittest.main(verbosity=2)
