#!/usr/bin/env python3
"""Synthetic tests for end-to-end policy reuse and parity logic."""

from __future__ import annotations

import unittest

from e2e_core import compare_parity, source_policy_records


def projection_row(case_id: str):
    return {
        "case_id": case_id,
        "sentence": "la casa azul",
        "tap": {"surface": "casa", "start_utf16": 3, "end_utf16": 7},
    }


def policy_row(case_id: str, selected: dict, selected_is_tap: bool, status: str = "EXPRESSION_SELECTED"):
    return {
        "case_id": case_id,
        "selected_span": selected,
        "selection_status": status,
        "selected_is_tap": selected_is_tap,
        "candidate_status": "UNIQUE" if not selected_is_tap else "NO_CANDIDATE",
        "candidate_count": 1 if not selected_is_tap else 0,
        "selector": "unique",
    }


class PolicyTests(unittest.TestCase):
    def test_three_policies_per_case(self) -> None:
        tap = {"surface": "casa", "start_utf16": 3, "end_utf16": 7}
        expanded = {"surface": "la casa", "start_utf16": 0, "end_utf16": 7}
        bundle = {
            "projection": [projection_row("GEN-0001")],
            "unique": [policy_row("GEN-0001", expanded, False)],
            "longest": [policy_row("GEN-0001", expanded, False, "AMBIGUOUS")],
        }
        rows = source_policy_records(bundle)
        self.assertEqual(len(rows), 3)
        self.assertEqual([row["policy"] for row in rows], ["baseline", "u_unique", "u_longest"])
        self.assertTrue(rows[0]["selected_is_tap"])
        self.assertEqual(rows[0]["selected_span"], tap)


class ParityTests(unittest.TestCase):
    def test_ok_parity(self) -> None:
        record = {
            "status": "OK",
            "extracted": {"primary": {"translation": "house", "target_en_span": {"surface": "house", "start": 0, "end": 5}}},
            "alignment": {"method": "simalign_argmax"},
        }
        result = compare_parity(record, "OK", {"surface": "house", "start": 0, "end": 5}, "house", None)
        self.assertTrue(result["match"])

    def test_abstain_reason_parity(self) -> None:
        record = {
            "status": "ABSTAIN",
            "extracted": {"primary": None},
            "alignment": {"method": "bergamot_native"},
            "raw_output": {"selection_error": "NO_ALIGNED_TARGET_TOKEN"},
        }
        result = compare_parity(record, "ABSTAIN", None, None, "NO_ALIGNED_TARGET_TOKEN")
        self.assertTrue(result["match"])
        result = compare_parity(record, "ABSTAIN", None, None, "EMPTY_TARGET_SPAN")
        self.assertFalse(result["match"])


if __name__ == "__main__":
    unittest.main(verbosity=2)
