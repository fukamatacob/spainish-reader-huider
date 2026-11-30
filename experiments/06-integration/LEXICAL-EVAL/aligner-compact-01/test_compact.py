#!/usr/bin/env python3
"""Synthetic and manifest tests for ALIGNER-COMPACT-01 (no model inference)."""

from __future__ import annotations

import json
import unittest

from compact_common import (
    BASE_DIR,
    INPUT_BUNDLE,
    INPUT_BUNDLE_SHA256,
    LOCAL,
    read_jsonl,
    sha256_file,
)
from simalign_core import utf16_slice


class ManifestTests(unittest.TestCase):
    def test_layer_mapping(self) -> None:
        manifest = json.loads((LOCAL / "model/truncated-manifest.json").read_text(encoding="utf-8"))
        self.assertEqual(manifest["derived_model"]["retained_encoder_layers"], 8)
        self.assertEqual(manifest["derived_model"]["hidden_states_index"], 8)
        self.assertEqual(manifest["derived_model"]["removed_encoder_layers"], [8, 9, 10, 11])
        self.assertEqual(manifest["derived_model"]["tensors"], manifest["derived_model"]["tensors"])
        self.assertTrue(manifest["derived_model"]["tensor_identity"].startswith("exact"))

    def test_onnx_fp32_manifest(self) -> None:
        manifest = json.loads((LOCAL / "model/onnx-fp32-manifest.json").read_text(encoding="utf-8"))
        self.assertEqual(manifest["opset"], 17)
        self.assertEqual(manifest["checker"], "PASS")
        self.assertEqual(manifest["graph"]["outputs"][0]["shape"], ["batch", "sequence", 768])
        names = {item["name"] for item in manifest["graph"]["inputs"]}
        self.assertEqual(names, {"input_ids", "attention_mask", "token_type_ids"})

    def test_int8_manifest(self) -> None:
        manifest = json.loads((LOCAL / "model/onnx-int8-manifest.json").read_text(encoding="utf-8"))
        self.assertEqual(manifest["candidate"], "dynamic-int8-per-channel-matmul")
        self.assertEqual(manifest["config"]["weight_type"], "QInt8")
        self.assertTrue(manifest["config"]["per_channel"])
        self.assertEqual(manifest["config"]["alternatives_tried"], 0)
        self.assertIsNone(manifest["config"]["calibration_dataset"])
        self.assertIn("MatMulInteger", manifest["graph"]["quantized_ops"])
        embeddings = [row for row in manifest["embeddings"] if row["name"].endswith("word_embeddings.weight")]
        self.assertEqual(len(embeddings), 1)
        self.assertEqual(embeddings[0]["data_type"], "FLOAT")


class InputTests(unittest.TestCase):
    def test_bundle_identity(self) -> None:
        self.assertEqual(sha256_file(INPUT_BUNDLE), INPUT_BUNDLE_SHA256)
        rows = read_jsonl(INPUT_BUNDLE)
        self.assertEqual(len(rows), 100)
        self.assertEqual(len({row["case_id"] for row in rows}), 100)
        for row in rows:
            self.assertTrue(
                row["u_longest_span"]["start_utf16"] <= row["tap"]["start_utf16"]
                and row["u_longest_span"]["end_utf16"] >= row["tap"]["end_utf16"]
            )
            self.assertEqual(
                utf16_slice(row["sentence"], row["tap"]["start_utf16"], row["tap"]["end_utf16"]),
                row["tap"]["surface"],
            )


class OutputTests(unittest.TestCase):
    def test_prediction_schema_and_spans(self) -> None:
        rows = read_jsonl(INPUT_BUNDLE)
        by_id = {row["case_id"]: row for row in rows}
        for configuration in ("full", "truncated", "onnx_fp32", "onnx_int8"):
            for method in ("argmax", "itermax"):
                for policy in ("tap", "u_longest"):
                    records = read_jsonl(
                        LOCAL / f"runs/{configuration}/predictions-{method}-{policy}.jsonl"
                    )
                    self.assertEqual(len(records), 100)
                    for record in records:
                        case = by_id[record["case_id"]]
                        self.assertEqual(record["status"] in {"OK", "ABSTAIN"}, True)
                        if record["status"] == "OK":
                            span = record["target_en_span"]
                            self.assertEqual(
                                utf16_slice(case["mt_text"], span["start"], span["end"]),
                                span["surface"],
                            )
                            self.assertEqual(record["primary_translation"], span["surface"])
                        else:
                            self.assertIsNone(record["target_en_span"])
                            self.assertIsNone(record["primary_translation"])
                            self.assertTrue(record["abstention_reason"])

    def test_no_silent_truncation(self) -> None:
        for configuration in ("full", "truncated", "onnx_fp32", "onnx_int8"):
            rows = read_jsonl(LOCAL / f"runs/{configuration}/model-inputs.jsonl")
            self.assertEqual(len(rows), 100)
            for row in rows:
                self.assertFalse(row["truncated"])
                self.assertLessEqual(row["sequence_length"], 512)

    def test_repeat_comparison(self) -> None:
        report = json.loads((BASE_DIR / "repeat-comparison.json").read_text(encoding="utf-8"))
        self.assertEqual(report["status"], "IDENTICAL")
        self.assertEqual(report["differences"], [])

    def test_int8_difference_counts(self) -> None:
        report = json.loads((BASE_DIR / "int8-differences.json").read_text(encoding="utf-8"))
        self.assertEqual(report["predictions_compared"], 400)
        self.assertEqual(report["pair_differences"], report["field_change_counts"]["pairs"])
        self.assertEqual(len(report["prediction_difference_index"]), report["prediction_differences"])


if __name__ == "__main__":
    unittest.main(verbosity=2)
