#!/usr/bin/env python3
"""R2 tests for the v3 dataset validator: positive data and combining marks."""
from __future__ import annotations

import pathlib
import shutil
import sys
import tempfile
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import validate_dev_set_v3 as validator  # noqa: E402

ROOT = pathlib.Path(__file__).resolve().parent.parent


class ValidatorV3Tests(unittest.TestCase):
    def setUp(self) -> None:
        self.temp = tempfile.TemporaryDirectory()
        self.base = pathlib.Path(self.temp.name) / "v2"
        shutil.copytree(ROOT, self.base)

    def tearDown(self) -> None:
        self.temp.cleanup()

    def test_positive_dataset(self) -> None:
        errors, distribution = validator.validate_dataset(base=self.base)
        self.assertEqual(errors, [])
        self.assertEqual(distribution["single_word"], 109)
        self.assertEqual(distribution["mwe"], 11)
        self.assertEqual(distribution["tap_only"], 115)
        self.assertEqual(distribution["given_span"], 5)

    def test_leading_combining_mark_rejected(self) -> None:
        # "a" + combining acute + "b": exact slice, but starts with a mark.
        errors = validator.check_span(
            "a\u0301b",
            {"surface": "\u0301b", "start_utf16": 1, "end_utf16": 3},
            "combining",
        )
        self.assertTrue(any("combining mark" in error for error in errors), errors)

    def test_combining_mark_is_not_rejected_without_leading_mark(self) -> None:
        errors = validator.check_span(
            "nin\u0303o",
            {"surface": "nin\u0303o", "start_utf16": 0, "end_utf16": 5},
            "combining",
        )
        self.assertEqual(errors, [])


if __name__ == "__main__":
    unittest.main()
