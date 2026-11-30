#!/usr/bin/env python3
"""Synthetic and manifest tests for ALIGNER-COMPACT-01 (no model inference)."""

from __future__ import annotations

import json
import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace

import numpy as np
import torch
from transformers import BertConfig, BertModel

from compact_aligner import capture_side_vectors, save_vectors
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
        self.assertGreater(len(manifest["derived_model"]["tensors"]), 0)
        self.assertTrue(manifest["derived_model"]["tensor_identity"].startswith("exact"))

    def test_layer_mapping_behavior(self) -> None:
        torch.manual_seed(0)
        common = dict(
            vocab_size=32,
            hidden_size=16,
            num_hidden_layers=8,
            num_attention_heads=2,
            intermediate_size=32,
            max_position_embeddings=32,
        )
        inputs = torch.tensor([[1, 2, 3, 4, 5, 2]])
        eight = BertModel(BertConfig(**common), add_pooling_layer=False).eval()
        with torch.no_grad():
            out8 = eight(inputs, output_hidden_states=True)
        self.assertEqual(len(out8.hidden_states), 9)
        self.assertTrue(torch.equal(out8.hidden_states[8], out8.last_hidden_state))
        nine = BertModel(BertConfig(**{**common, "num_hidden_layers": 9}), add_pooling_layer=False).eval()
        with torch.no_grad():
            out9 = nine(inputs, output_hidden_states=True)
        self.assertEqual(len(out9.hidden_states), 10)
        self.assertFalse(torch.equal(out9.hidden_states[8], out9.last_hidden_state))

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


class VectorCaptureTests(unittest.TestCase):
    def test_capture_uses_distinct_batch_rows_and_lengths(self) -> None:
        outputs = torch.arange(2 * 6 * 4, dtype=torch.float32).reshape(2, 6, 4)
        mask = torch.tensor([[1, 1, 1, 1, 0, 0], [1, 1, 1, 1, 1, 0]])
        captured = capture_side_vectors(outputs, mask, source_count=2, target_count=3)
        self.assertTrue(np.array_equal(captured["source"], outputs[0, 1:3].numpy()))
        self.assertTrue(np.array_equal(captured["target"], outputs[1, 1:4].numpy()))
        self.assertFalse(np.array_equal(captured["source"], captured["target"]))
        self.assertEqual(captured["source"].shape, (2, 4))
        self.assertEqual(captured["target"].shape, (3, 4))
        self.assertEqual(captured["source_attention_mask"].tolist(), [1, 1, 1, 1, 0, 0])
        self.assertEqual(captured["target_attention_mask"].tolist(), [1, 1, 1, 1, 1, 0])

    def test_capture_rejects_wrong_batch_or_mask(self) -> None:
        outputs = torch.zeros(1, 5, 4)
        mask = torch.ones(1, 5, dtype=torch.long)
        with self.assertRaises(Exception):
            capture_side_vectors(outputs, mask, 2, 2)
        outputs = torch.zeros(2, 6, 4)
        mask = torch.tensor([[1, 1, 0, 0, 0, 0], [1, 1, 1, 0, 0, 0]])
        with self.assertRaises(Exception):
            capture_side_vectors(outputs, mask, 2, 3)

    def test_saved_npz_contains_both_batch_rows(self) -> None:
        outputs = torch.arange(2 * 6 * 4, dtype=torch.float32).reshape(2, 6, 4)
        mask = torch.tensor([[1, 1, 1, 1, 0, 0], [1, 1, 1, 1, 1, 0]])
        loader = SimpleNamespace(
            last_outputs=outputs,
            last_inputs={"attention_mask": mask},
        )
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "case.npz"
            save_vectors(path, loader, 2, 3)
            loaded = np.load(path)
            self.assertTrue(np.array_equal(loaded["source"], outputs[0, 1:3].numpy()))
            self.assertTrue(np.array_equal(loaded["target"], outputs[1, 1:4].numpy()))
            self.assertIn("source_attention_mask", loaded)
            self.assertIn("target_attention_mask", loaded)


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

    def test_corrected_vectors_are_genuine_sides(self) -> None:
        path = LOCAL / "corrected/runs/full/vectors/GEN-0001.npz"
        z = np.load(path)
        self.assertIn("source_attention_mask", z)
        self.assertIn("target_attention_mask", z)
        self.assertNotEqual(z["source"].shape, z["target"].shape)
        count = min(z["source"].shape[0], z["target"].shape[0])
        self.assertFalse(np.array_equal(z["source"][:count], z["target"][:count]))

    def test_corrected_repeat_vector_sets(self) -> None:
        report = json.loads(
            (LOCAL / "evidence-r1/repeat-comparison-corrected.json").read_text(encoding="utf-8")
        )
        self.assertEqual(report["status"], "IDENTICAL")
        for entry in report["configurations"].values():
            self.assertTrue(entry["vector_file_set_equal"])
            self.assertEqual(entry["vector_file_count_run1"], 100)
            self.assertEqual(entry["vector_file_count_run2"], 100)
            self.assertEqual(len(entry["vectors"]), 100)

    def test_int8_difference_counts(self) -> None:
        report = json.loads((BASE_DIR / "int8-differences.json").read_text(encoding="utf-8"))
        self.assertEqual(report["predictions_compared"], 400)
        self.assertEqual(report["pair_differences"], report["field_change_counts"]["pairs"])
        self.assertEqual(len(report["prediction_difference_index"]), report["prediction_differences"])


if __name__ == "__main__":
    unittest.main(verbosity=2)
