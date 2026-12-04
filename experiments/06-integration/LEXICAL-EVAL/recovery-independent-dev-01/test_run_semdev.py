"""Synthetic orchestration tests. The frozen model-bearing modules are never imported."""

import ast
import base64
import contextlib
import copy
import io
import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import patch

import numpy as np
import torch
from sklearn.metrics.pairwise import cosine_similarity

import run_semdev as run


def verified_nodes(role):
    pin = run.PINS[role]
    data = pin.path.read_bytes()
    if run.digest(data) != pin.sha256 or len(data) != pin.size:
        raise AssertionError(f"unverified frozen source for {role}")
    return ast.parse(data, filename=str(pin.path)).body


def load_frozen_subset(role, names, **namespace):
    """Compile the exact selected definitions without executing model-runtime imports."""
    nodes = [node for node in verified_nodes(role) if getattr(node, "name", None) in names]
    if {node.name for node in nodes} != set(names):
        raise AssertionError(f"missing frozen definitions for {role}")
    namespace["__name__"] = role + "_test_subset"
    future = ast.parse("from __future__ import annotations").body
    exec(compile(ast.Module(body=future + nodes, type_ignores=[]),
                 str(run.PINS[role].path), "exec"), namespace)
    return SimpleNamespace(**namespace)


def synthetic_alignment(core, *, make_session=None, tokenizer=None):
    original = next(
        node for node in verified_nodes("simalign_source")
        if getattr(node, "name", None) == "SentenceAligner"
    )
    selected = {"get_word_aligns", "get_similarity", "apply_distortion", "get_alignment_matrix"}
    original.body = [node for node in original.body if getattr(node, "name", None) in selected]
    if {node.name for node in original.body} != selected:
        raise AssertionError("upstream inter definitions changed")
    namespace = {"np": np, "cosine_similarity": cosine_similarity}
    future = ast.parse("from __future__ import annotations").body
    exec(compile(ast.Module(body=future + [original], type_ignores=[]),
                 str(run.PINS["simalign_source"].path), "exec"), namespace)
    aligner_class = namespace["SentenceAligner"]
    compact_error = load_frozen_subset("compact_common", {"CompactError"}).CompactError
    compact = load_frozen_subset(
        "compact_aligner", {"OnnxEmbeddingLoader", "capture_side_vectors", "make_sentence_aligner"},
        np=np, torch=torch, CompactError=compact_error,
    )

    def make_sentence_aligner(loader):
        # The real compact factory is executed with only its upstream class import substituted.
        with patch.dict(sys.modules, {"simalign.simalign": SimpleNamespace(SentenceAligner=aligner_class)}):
            return compact.make_sentence_aligner(loader)

    implementation = SimpleNamespace(
        OnnxEmbeddingLoader=compact.OnnxEmbeddingLoader,
        capture_side_vectors=compact.capture_side_vectors,
        make_sentence_aligner=make_sentence_aligner,
    )
    session = (make_session or FakeSession)()
    runtime = run.AlignmentRuntime(implementation, core, np, tokenizer or FakeTokenizer(),
                                   session, hidden_size=3)
    return runtime, session, aligner_class


class FakeTokenizer:
    """Synthetic wordpiece and padding boundary, with production-shaped tensors."""

    def tokenize(self, word):
        if word == "limones":
            return ["lim", "##ones"]
        return [word]

    def __call__(self, batch, **options):
        sides = [[piece for word in side for piece in self.tokenize(word)] for side in batch]
        length = max(map(len, sides)) + 2
        ids = [[101] + list(range(10, 10 + len(side))) + [102] + [0] * (length - len(side) - 2)
               for side in sides]
        mask = [[1] * (len(side) + 2) + [0] * (length - len(side) - 2) for side in sides]
        return {
            "input_ids": torch.tensor(ids, dtype=torch.int64),
            "attention_mask": torch.tensor(mask, dtype=torch.int64),
            "token_type_ids": torch.zeros((2, length), dtype=torch.int64),
        }


class FakeSession:
    def __init__(self):
        self.feeds = []
        self.failure = None

    def get_inputs(self):
        return [SimpleNamespace(name=name) for name in ("input_ids", "attention_mask", "token_type_ids")]

    def get_outputs(self):
        return [SimpleNamespace(name="last_hidden_state")]

    def run(self, names, feed):
        self.feeds.append({name: tensor.copy() for name, tensor in feed.items()})
        if self.failure == "exception":
            raise Exception("synthetic execution error")
        result = np.zeros((*feed["input_ids"].shape, 3), dtype=np.float32)
        result[:, 0, :] = [4, 4, 4]  # [CLS], deliberately different from active vectors
        for row in result:
            for index in range(1, len(row)):
                row[index, (index - 1) % 3] = 1
        if self.failure == "nan":
            result[1, 0, 0] = np.nan  # Finite checks include positions excluded from matching.
        if self.failure == "shape":
            result = result[:, :, :1]
        return [result]


def input_row(case_id="SD03-0001", sentence="🐝 limones", tap=None):
    if tap is None:
        tap = {"surface": "limones", "start_utf16": 3, "end_utf16": 10}
    return {"case_id": case_id, "sentence": sentence, "tap": tap}


def input_bytes(rows):
    return b"".join(run.json_bytes(row) + b"\n" for row in rows)


def probe_record(row, **changes):
    return {
        "case_id": row["case_id"], "source_text": row["sentence"],
        "translation": "Bees like fruit", "html_projection": "<em>Different content</em>",
        "alignments": [], **changes,
    }


class RunTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.mwe = run.load_pinned("mwe_core", "mwe_core")
        cls.core = run.load_pinned("simalign_core", "simalign_core")
        cls.adapter = run.load_pinned("run_bergamot", "bergamot_adapter")

    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name).resolve()

    def load(self, raw, count=1):
        return run.load_cases(raw, self.mwe, self.core, expected_hash=run.digest(raw), count=count)

    def test_strict_envelope_and_utf16_supplementary_character(self):
        row = input_row()
        raw = input_bytes([row])
        [actual] = self.load(raw)
        self.assertEqual(actual["tap"], row["tap"])
        self.assertEqual(actual["input_mode"], "tap_only")
        self.assertIsNone(actual["given_span"])
        self.assertEqual(actual["input_record_sha256"], run.digest(raw[:-1]))
        self.assertEqual(actual["model_input_sha256"], self.core.model_input_sha256(actual))
        self.assertEqual(self.adapter.make_request(actual), ("SD03-0001", 5, 12))
        with self.assertRaisesRegex(run.RunError, "SHA-256"):
            run.load_cases(raw, self.mwe, self.core, expected_hash="0" * 64, count=1)

    def test_rejects_bad_envelopes(self):
        row = input_row()
        variants = [
            (b'{"case_id":"a","case_id":"b","sentence":"x","tap":{}}\n', "duplicate JSON"),
            (input_bytes([{"case_id": "x", "sentence": "hola"}]), "fields"),
            (input_bytes([{**row, "given_span": None}]), "fields"),
            (input_bytes([{**row, "tap": {**row["tap"], "gold": "x"}}]), "fields"),
            (input_bytes([{**row, "tap": {**row["tap"], "start_utf16": True}}]), "integers"),
            (input_bytes([{**row, "tap": {"surface": "🐝", "start_utf16": 1, "end_utf16": 2}}]),
             "surrogate"),
            (input_bytes([{**row, "tap": {**row["tap"], "end_utf16": 11}}]), "out of bounds"),
            (input_bytes([{**row, "tap": {**row["tap"], "surface": "LIMONES"}}]), "surface mismatch"),
            (input_bytes([{**row, "sentence": " " }]), "invalid input sentence"),
            (input_bytes([{**row, "case_id": "__WARMUP__"}]), "invalid input case ID"),
            (b"", "expected exactly"),
            (b"\n", "empty input JSONL line"),
        ]
        for raw, error in variants:
            with self.subTest(expected_error=error), self.assertRaisesRegex(ValueError, error):
                self.load(raw)
        other = input_row(sentence="🪴 limones")
        with self.assertRaisesRegex(run.RunError, "duplicate input ID or sentence"):
            self.load(input_bytes([row, other]), 2)
        with self.assertRaisesRegex(run.RunError, "duplicate input ID or sentence"):
            self.load(input_bytes([row, {**row, "case_id": "SD03-0002"}]), 2)

    def test_punctuation_tap_is_rejected_at_preflight(self):
        row = input_row(sentence="Hola.", tap={"surface": ".", "start_utf16": 4, "end_utf16": 5})
        with self.assertRaisesRegex(run.RunError, "tap: no lexical source token"):
            self.load(input_bytes([row]))

    def inventory(self, *sequences):
        entries = [{"entry_id": str(index)} for index in range(len(sequences))]
        rows = [{"tokens": sequence.split(), "entry_ids": [str(index)]}
                for index, sequence in enumerate(sequences)]
        inventory_file = self.root / "synthetic-inventory.json"
        inventory_file.write_bytes(run.json_bytes({
            "schema_version": "mwe-source-inventory-v1", "entries": entries, "sequences": rows,
        }))
        return self.mwe.InventoryIndex(*self.mwe.load_inventory(inventory_file))

    def test_frozen_u_longest_nested_tie_tap_and_whole_sequence(self):
        row = input_row(sentence="Agua de coco fría",
                        tap={"surface": "coco", "start_utf16": 8, "end_utf16": 12})
        snapshots = copy.deepcopy(row)
        scenarios = [
            (("de coco", "agua de coco"), "EXPRESSION_SELECTED", "Agua de coco", 2),
            (("de coco", "coco fría"), "AMBIGUOUS", "coco", 2),
            (("agua de",), "TAP_ONLY", "coco", 0),
            (("agua de coco fría",), "EXPRESSION_SELECTED", "Agua de coco fría", 1),
        ]
        for sequences, status, surface, count in scenarios:
            with self.subTest(sequences=sequences):
                chosen = run.choose_source(row, self.mwe, self.inventory(*sequences))
                self.assertEqual(chosen["status"], status)
                self.assertEqual(chosen["selected_span"]["surface"], surface)
                self.assertEqual(chosen["candidate_count"], count)
                self.assertEqual(chosen["selected_is_tap"], status != "EXPRESSION_SELECTED")
                self.assertEqual(chosen["selected_span"], self.mwe.select_longest(
                    self.inventory(*sequences).exhaustive(
                        row["sentence"], self.mwe.tokenize(row["sentence"]), 2, 2),
                    row["tap"],
                )["selected_span"])
        self.assertEqual(row, snapshots)

    def test_probe_errors_missing_duplicate_unexpected_and_source_mismatch(self):
        cases = [
            input_row(case_id=f"SD03-{index:04d}", sentence=f"🐝 limones {index}")
            for index in range(6)
        ]
        payload = input_bytes([
            probe_record(cases[0]), probe_record(cases[0]), probe_record(cases[1], source_text="extra"),
            {"case_id": cases[2]["case_id"], "error": "engine failed"}, probe_record(cases[4]),
            probe_record(cases[5], case_id="UNEXPECTED"), {"not_case_id": True},
        ])
        result, info = run.parse_probe(cases, payload, self.adapter, 0)
        self.assertEqual(info["returned_lines"], 7)
        self.assertEqual(info["returned_records"], 6)
        self.assertEqual(info["missing_records"], 2)
        self.assertEqual([item["reason"] for item in result.values()], [
            "DUPLICATE_ID", "SOURCE_MISMATCH", "PROBE_RECORD_ERROR", "PROBE_PROTOCOL_ERROR",
            "MISSING_PROBE_RECORD", "MISSING_PROBE_RECORD",
        ])
        self.assertEqual(result[cases[4]["case_id"]]["unaccepted_mt"]["mt_provenance"],
                         "bergamot_probe.translation")
        self.assertEqual(len(info["protocol_violations"]), 4)

    def test_probe_historical_record_validation_and_nonzero_exit(self):
        row = input_row()
        for changed in ({"translation": ""}, {"html_error": "invalid"}, {"html_projection": ""},
                        {"alignments": None}, {"error": "failed"}):
            with self.subTest(changed=changed):
                result, _ = run.parse_probe([row], input_bytes([probe_record(row, **changed)]),
                                            self.adapter, 0)
                self.assertEqual(result[row["case_id"]]["reason"], "PROBE_RECORD_ERROR")
        result, _ = run.parse_probe([row], input_bytes([probe_record(row)]), self.adapter, 9)
        self.assertEqual(result[row["case_id"]]["reason"], "PROBE_PROCESS_ERROR")

    def test_fake_probe_launch_failure_keeps_empty_raw_files_and_placeholders(self):
        called = []

        def launch(*args, **kwargs):
            called.append(args)
            raise FileNotFoundError("synthetic probe absent")

        row = self.load(input_bytes([input_row()]))[0]
        results, info = run.probe_batch([row], self.adapter, self.root, invoke=launch)
        self.assertEqual(len(called), 1)
        self.assertEqual(info["requests_prepared"], 1)
        self.assertEqual(info["requests_submitted"], 0)
        self.assertFalse(info["subprocess_started"])
        self.assertIsNone(info["exit_code"])
        self.assertIsNone(info["native_service_translate_requests"]["count_from_complete_responses"])
        self.assertEqual(info["sha256"]["probe-stdout.bin"], run.digest(b""))
        self.assertEqual(results[row["case_id"]]["reason"], "MISSING_PROBE_RECORD")

    def test_all_inputs_without_warmup_or_retry_and_exact_mt_provenance(self):
        rows = [input_row(case_id=f"SD03-{index:04d}", sentence=f"🐝 limones {index}")
                for index in range(1, run.COUNT + 1)]
        cases = self.load(input_bytes(rows), run.COUNT)
        runtime, session, _ = synthetic_alignment(self.core)
        invocations = []
        records = [probe_record(row, translation="Bees love lemons") for row in rows[:-2]]
        records.append({"case_id": rows[-1]["case_id"], "error": "synthetic engine failure"})
        raw, stderr = input_bytes(records), b"synthetic probe log\n"

        def fake_probe(argv, *, input, stdout, stderr, cwd, check):
            self.assertEqual(argv, [str(run.PINS["probe"].path), "--model-config-paths",
                                    str(run.PINS["probe_config"].path)])
            self.assertEqual(cwd, run.PROBE_CWD)
            self.assertFalse(check)
            invocations.append(input)
            requests = [line.split(b"\t") for line in input.splitlines()]
            self.assertEqual(len(requests), run.COUNT)
            self.assertNotIn(b"__WARMUP__", input)
            for request, case in zip(requests, cases, strict=True):
                case_id, start, end, sentence = request
                self.assertEqual(case_id.decode(), case["case_id"])
                self.assertEqual((start, end), (b"5", b"12"))
                self.assertEqual(base64.b64decode(sentence).decode(), case["sentence"])
            stdout.write(raw)
            stderr.write(b"synthetic probe log\n")
            return subprocess.CompletedProcess(argv, 0)

        output = run.reserve_output(self.root / "results", self.root)
        summary = run.run_batch(cases, self.adapter, self.mwe, self.inventory(), runtime, output,
                                invoke=fake_probe)
        run.seal_output(output)
        self.assertEqual(len(invocations), 1)
        self.assertEqual(summary["cases"], run.COUNT)
        self.assertEqual(summary["records"], run.COUNT)
        self.assertEqual(summary["extraction_counts"]["ERROR"], 2)
        self.assertEqual(summary["probe"]["requests_submitted"], run.COUNT)
        self.assertEqual(summary["probe"]["returned_records"], run.COUNT - 1)
        self.assertEqual(summary["probe"]["missing_records"], 1)
        self.assertEqual(summary["probe"]["warmup_requests"], 0)
        self.assertEqual(summary["probe"]["retries"], 0)
        native = summary["probe"]["native_service_translate_requests"]
        self.assertEqual(native["upper_bound"], run.COUNT)
        self.assertIsNone(native["count_from_complete_responses"])
        self.assertEqual(summary["paired_alignment_calls"], run.COUNT - 2)
        self.assertEqual(summary["onnx_session_run_calls"], run.COUNT - 2)
        self.assertEqual(len(session.feeds), run.COUNT - 2)
        self.assertEqual((output / "probe-stdout.bin").read_bytes(), raw)
        self.assertEqual((output / "probe-stderr.bin").read_bytes(), stderr)
        for line in (output / "SHA256SUMS").read_text().splitlines():
            sha256, filename = line.split("  ", 1)
            self.assertEqual(run.file_digest(output / filename), sha256)
        observed = [json.loads(line) for line in (output / "records.jsonl").read_bytes().splitlines()]
        self.assertEqual([item["case_id"] for item in observed], [row["case_id"] for row in cases])
        self.assertEqual(observed[0]["mt"]["mt_text"], "Bees love lemons")
        self.assertEqual(observed[0]["mt"]["mt_sha256"], run.digest(b"Bees love lemons"))
        self.assertEqual(observed[0]["mt"]["mt_provenance"], "bergamot_probe.translation")
        self.assertEqual(observed[-2]["mt"]["reason"], "MISSING_PROBE_RECORD")
        self.assertEqual(observed[-1]["mt"]["reason"], "PROBE_RECORD_ERROR")
        self.assertTrue(all(item["source_selection"]["status"] == "TAP_ONLY" for item in observed))

    def test_evidence_supports_first_tie_replay_and_frozen_extraction(self):
        row = self.load(input_bytes([input_row()]))[0]
        selection = run.choose_source(row, self.mwe, self.inventory())
        runtime, session, aligner_class = synthetic_alignment(self.core)
        path = self.root / "single.npz"
        extraction, evidence = runtime.align(row, {"mt_text": "Fruit"}, selection, path)
        self.assertEqual(extraction["status"], "ABSTAIN")
        self.assertEqual(extraction["abstention_reason"], "NO_ALIGNED_TARGET_TOKEN")
        self.assertEqual(runtime.paired_calls, 1)
        self.assertEqual(len(session.feeds), 1)
        self.assertEqual(evidence["bpe_to_word"], [[0, 1, 1], [0]])
        with np.load(path, allow_pickle=False) as arrays:
            self.assertEqual(arrays["source_pre_slice"].shape, (5, 3))
            self.assertEqual(arrays["target_pre_slice"].shape, (5, 3))
            self.assertEqual(arrays["source_post_slice"].shape, (3, 3))
            self.assertEqual(arrays["target_post_slice"].shape, (1, 3))
            np.testing.assert_array_equal(arrays["feed_attention_mask"], [[1] * 5, [1, 1, 1, 0, 0]])
            for name in ("input_ids", "attention_mask", "token_type_ids"):
                np.testing.assert_array_equal(arrays[f"feed_{name}"], session.feeds[0][name])
            links, pairs = run.replay_inter(aligner_class, np, arrays["source_post_slice"],
                                            arrays["target_post_slice"], *evidence["bpe_to_word"])
        self.assertEqual(links, [(0, 0)])
        self.assertEqual(pairs, [(0, 0)])
        tied = np.ones((2, 3), dtype=np.float32)
        self.assertEqual(run.replay_inter(aligner_class, np, tied, tied, [1, 2], [3, 4]),
                         ([(0, 0)], [(1, 3)]))
        target = "🐝 Fruit"
        extraction, _ = runtime.align(row, {"mt_text": target}, selection, self.root / "lexical.npz")
        self.assertEqual(extraction["status"], "OK")
        self.assertEqual(extraction["primary_translation"], "Fruit")
        self.assertEqual(extraction["target_span"], {"surface": "Fruit", "start": 3, "end": 8})

    def test_invalid_feed_is_stopped_before_session_run(self):
        for kind in ("mask", "shape", "dtype", "count", "overlength", "input_ids", "token_types"):
            with self.subTest(kind=kind):
                class BrokenTokenizer(FakeTokenizer):
                    def tokenize(self, word):
                        return [word] * 512 if kind == "overlength" else super().tokenize(word)

                    def __call__(self, batch, **options):
                        result = super().__call__(batch, **options)
                        if kind == "mask":
                            result["attention_mask"][1, 3] = 257
                        elif kind == "shape":
                            result["input_ids"] = result["input_ids"][:1]
                        elif kind == "dtype":
                            result["token_type_ids"] = result["token_type_ids"].float()
                        elif kind == "count":
                            result["attention_mask"][1, 2] = 0
                        elif kind == "input_ids":
                            result["input_ids"][0, 0] = run.VOCAB_SIZE
                        elif kind == "token_types":
                            result["token_type_ids"][0, 0] = -1
                        return result

                row = self.load(input_bytes([input_row()]))[0]
                selection = run.choose_source(row, self.mwe, self.inventory())
                runtime, session, _ = synthetic_alignment(self.core, tokenizer=BrokenTokenizer())
                result, info = runtime.align(row, {"mt_text": "Fruit"}, selection, self.root / f"{kind}.npz")
                self.assertEqual(result["status"], "ERROR")
                self.assertEqual(info["onnx_session_run_calls"], 0)
                self.assertEqual(len(session.feeds), 0)

    def test_punctuation_selected_span_is_rejected_before_alignment(self):
        row = input_row(sentence="Hola.", tap={"surface": "Hola", "start_utf16": 0, "end_utf16": 4})
        row = self.load(input_bytes([row]))[0]
        selection = {"selected_span": {"surface": ".", "start_utf16": 4, "end_utf16": 5}}
        runtime, session, _ = synthetic_alignment(self.core)
        path = self.root / "punctuation.npz"
        result, evidence = runtime.align(row, {"mt_text": "Hello"}, selection, path)
        self.assertEqual(runtime.paired_calls, 0)
        self.assertEqual(evidence["onnx_session_run_calls"], 0)
        self.assertEqual(session.feeds, [])
        self.assertEqual(result["status"], "ERROR")
        self.assertEqual(result["detail"], "selected source: no lexical source token")
        self.assertFalse(path.exists())

    def test_extra_padding_is_rejected_before_session_run(self):
        class ExtraPaddingTokenizer(FakeTokenizer):
            def __call__(self, batch, **options):
                result = super().__call__(batch, **options)
                return {name: torch.nn.functional.pad(tensor, (0, 1))
                        for name, tensor in result.items()}

        row = self.load(input_bytes([input_row()]))[0]
        selection = run.choose_source(row, self.mwe, self.inventory())
        runtime, session, _ = synthetic_alignment(self.core, tokenizer=ExtraPaddingTokenizer())
        path = self.root / "extra-padding.npz"
        result, evidence = runtime.align(row, {"mt_text": "Fruit"}, selection, path)
        self.assertEqual(session.feeds, [])
        self.assertEqual(evidence["onnx_session_run_calls"], 0)
        self.assertEqual(result["status"], "ERROR")
        self.assertEqual(result["detail"], "padded sequence length 6 != 5")

    def test_valid_unequal_lengths_with_either_side_padded(self):
        row = input_row(sentence="Hola.", tap={"surface": "Hola", "start_utf16": 0, "end_utf16": 4})
        row = self.load(input_bytes([row]))[0]
        selection = run.choose_source(row, self.mwe, self.inventory())
        for target, mask in (
            ("Hi", [[1, 1, 1, 1], [1, 1, 1, 0]]),
            ("Hi to you", [[1, 1, 1, 1, 0], [1, 1, 1, 1, 1]]),
        ):
            with self.subTest(target=target):
                runtime, session, _ = synthetic_alignment(self.core)
                path = self.root / f"padded-{len(mask[0])}.npz"
                result, evidence = runtime.align(row, {"mt_text": target}, selection, path)
                self.assertEqual(result["status"], "OK")
                self.assertEqual(evidence["onnx_session_run_calls"], 1)
                self.assertEqual(len(session.feeds), 1)
                np.testing.assert_array_equal(session.feeds[0]["attention_mask"], mask)

    def test_paired_call_cap_and_optional_token_type_tensor(self):
        class NoTypesSession(FakeSession):
            def get_inputs(self):
                return super().get_inputs()[:2]

        row = self.load(input_bytes([input_row()]))[0]
        selection = run.choose_source(row, self.mwe, self.inventory())
        runtime, session, _ = synthetic_alignment(self.core, make_session=NoTypesSession)
        runtime.onnx_calls = runtime.paired_calls = run.COUNT - 1
        path = self.root / "last.npz"
        result, _ = runtime.align(row, {"mt_text": "Fruit"}, selection, path)
        self.assertEqual(result["status"], "ABSTAIN")
        self.assertEqual(runtime.paired_calls, run.COUNT)
        self.assertEqual(runtime.onnx_calls, run.COUNT)
        with np.load(path, allow_pickle=False) as arrays:
            self.assertNotIn("feed_token_type_ids", arrays)
        result, evidence = runtime.align(row, {"mt_text": "Fruit"}, selection, self.root / "extra.npz")
        self.assertEqual(result["status"], "ERROR")
        self.assertEqual(evidence["onnx_session_run_calls"], 0)
        self.assertEqual(len(session.feeds), 1)

    def test_compact_and_upstream_model_modules_stay_unimported(self):
        for package in ("compact_aligner", "simalign", "simalign.simalign", "onnxruntime"):
            self.assertNotIn(package, sys.modules)

    def test_bad_output_or_exception_has_no_stale_slices_or_retry(self):
        row = self.load(input_bytes([input_row()]))[0]
        selection = run.choose_source(row, self.mwe, self.inventory())
        runtime, session, _ = synthetic_alignment(self.core)
        first, _ = runtime.align(row, {"mt_text": "Fruit"}, selection, self.root / "first.npz")
        self.assertEqual(first["status"], "ABSTAIN")
        for kind in ("nan", "shape", "exception"):
            with self.subTest(kind=kind):
                session.failure = kind
                previous = runtime.onnx_calls
                path = self.root / f"{kind}.npz"
                error, evidence = runtime.align(row, {"mt_text": "Fruit"}, selection, path)
                self.assertEqual(error["status"], "ERROR")
                self.assertIsNone(error["primary_translation"])
                self.assertEqual(runtime.onnx_calls, previous + 1)
                self.assertEqual(evidence["onnx_session_run_calls"], 1)
                with np.load(path, allow_pickle=False) as arrays:
                    self.assertIn("feed_input_ids", arrays)
                    self.assertNotIn("source_post_slice", arrays)
                    if kind == "nan":
                        self.assertTrue(np.isnan(arrays["target_pre_slice"][0, 0]))
        self.assertEqual(len(session.feeds), 4)

    def test_rejects_manifest_and_output_before_construction_or_call(self):
        manifest = self.root / "manifest.json"
        state = copy.deepcopy(run.manifest_identity())
        state["roles"]["onnx_int8"]["path"] = str(self.root / "same-onnx")
        manifest.write_bytes(run.json_bytes(state))
        common_args = ["--manifest", str(manifest), "--output", str(self.root / "out"),
                       "--input", str(self.root / "absent")]
        with patch.object(run, "check_environment") as environment:
            with contextlib.redirect_stderr(io.StringIO()), self.assertRaises(SystemExit) as missing:
                run.main(common_args)
            self.assertEqual(missing.exception.code, 2)
            with self.assertRaisesRegex(run.RunError, "unexpected origin"):
                run.main([*common_args, "--execution-mode", run.AUTHORIZATION])
        environment.assert_not_called()
        self.assertFalse((self.root / "out").exists())

        trusted = self.root / "trusted"
        trusted.write_bytes(b"synthetic")
        pin = run.Pin(trusted, run.digest(b"synthetic"), len(b"synthetic"))
        run.validate_roles({"test": pin.as_record()}, {"test": pin})
        same = self.root / "alternative"
        same.write_bytes(b"synthetic")
        with self.assertRaisesRegex(run.RunError, "unexpected origin"):
            run.validate_roles({"test": {**pin.as_record(), "path": str(same)}}, {"test": pin})
        trusted.write_bytes(b"changed!!")
        with self.assertRaisesRegex(run.RunError, "file identity differs"):
            run.validate_roles({"test": pin.as_record()}, {"test": pin})
        module = SimpleNamespace(__name__="synthetic", __file__=str(same))
        with self.assertRaisesRegex(run.RunError, "unexpected import origin"):
            run.check_module_origin(module, trusted)

        output = run.reserve_output(self.root / "out", self.root)
        (output / "existing").write_bytes(b"preserved")
        with self.assertRaises(FileExistsError):
            run.reserve_output(output, self.root)
        self.assertEqual((output / "existing").read_bytes(), b"preserved")
        with self.assertRaisesRegex(run.RunError, "private directory"):
            run.reserve_output(output / "deeper", self.root)


if __name__ == "__main__":
    unittest.main()
