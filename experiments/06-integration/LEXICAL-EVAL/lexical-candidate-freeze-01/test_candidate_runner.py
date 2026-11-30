#!/usr/bin/env python3
"""Synthetic Phase 0 tests for LEXICAL-CANDIDATE-FREEZE-01.

No neural model, tokenizer, ONNX runtime or inventory is loaded here.
"""

from __future__ import annotations

import json
import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import adapters
from candidate_contracts import CandidateResult as ContractCandidateResult
from candidate_runner import (
    REQUIRED_ASSETS,
    AssetError,
    Backends,
    CandidateResult,
    InputError,
    InputRow,
    SelectionError,
    SpanSelection,
    Translation,
    evaluate,
    load_freeze_spec,
    load_input,
    load_trusted_identities,
    preflight,
    sha256_text,
    validate_output_location,
    validate_tap,
    validate_selection,
    validate_target_span,
    verify_freeze,
)
from model_guards import validate_bpe_lengths, validate_model_input_arrays

BASE = Path(__file__).resolve().parent


def write_jsonl(path: Path, rows: list[dict]) -> None:
    path.write_text(
        "".join(json.dumps(row, ensure_ascii=False, sort_keys=True) + "\n" for row in rows),
        encoding="utf-8",
    )


def make_spec(directory: Path) -> tuple[Path, Path, dict, dict]:
    assets = {}
    identities = []
    for index, role in enumerate(REQUIRED_ASSETS):
        path = directory / f"{role}.bin"
        data = f"{role}:{index}\n".encode("utf-8")
        path.write_bytes(data)
        digest = __import__("hashlib").sha256(data).hexdigest()
        assets[role] = {"path": path.name}
        identities.append({"role": role, "sha256": digest, "bytes": len(data)})
    spec = {"schema_version": "lexical-candidate-freeze-spec-v2", "assets": assets}
    spec_path = directory / "freeze-spec.json"
    spec_path.write_text(json.dumps(spec, sort_keys=True, indent=2) + "\n", encoding="utf-8")
    identities_path = directory / "identities.json"
    identities_path.write_text(json.dumps({"schema_version": "lexical-candidate-freeze-public-v1", "assets": identities, "code": {}}, sort_keys=True, indent=2) + "\n", encoding="utf-8")
    return spec_path, identities_path, spec, {"assets": {item["role"]: item for item in identities}, "code": {}, "source": str(identities_path)}


def row(case_id: str = "CASE-1", sentence: str = "El gato duerme.", surface: str = "gato") -> InputRow:
    start = len(sentence[: sentence.index(surface)].encode("utf-16-le")) // 2
    tap = {
        "surface": surface,
        "start_utf16": start,
        "end_utf16": start + len(surface.encode("utf-16-le")) // 2,
    }
    return InputRow(
        case_id=case_id,
        sentence=sentence,
        tap=tap,
        line_sha256="line-" + case_id,
        line_number=1,
    )


def selection(item: InputRow, surface: str | None = None) -> SpanSelection:
    if surface is None:
        return SpanSelection("TAP_ONLY", item.tap, True, "NO_CANDIDATE", 0)
    start = len(item.sentence[: item.sentence.index(surface)].encode("utf-16-le")) // 2
    return SpanSelection(
        "EXPRESSION_SELECTED",
        {"surface": surface, "start_utf16": start, "end_utf16": start + len(surface.encode("utf-16-le")) // 2},
        False,
        "UNIQUE",
        1,
    )


class FakeSelector:
    def __init__(self, surfaces: dict[str, str] | None = None):
        self.surfaces = surfaces or {}

    def __call__(self, item: InputRow) -> SpanSelection:
        return selection(item, self.surfaces.get(item.case_id))


class FakeTranslator:
    def __init__(self, text: str = "The cat sleeps."):
        self.text = text
        self.calls = []

    def __call__(self, cases: list[tuple[InputRow, SpanSelection]]) -> dict[str, Translation]:
        self.calls.append([item.case_id for item, _ in cases])
        return {
            item.case_id: Translation(self.text, sha256_text(self.text), {"raw": "synthetic"})
            for item, _ in cases
        }


def fake_result(item: InputRow, selected: SpanSelection, translation: Translation, status: str = "OK") -> CandidateResult:
    if status == "ABSTAIN":
        return CandidateResult("ABSTAIN", None, None, "NO_ALIGNED_TARGET_TOKEN", {"mt_sha256": translation.sha256})
    if status == "ERROR":
        return CandidateResult("ERROR", None, None, None, {"mt_sha256": translation.sha256}, {"code": "FAKE_ERROR", "message": "synthetic"})
    return CandidateResult(
        "OK",
        {"surface": "cat", "start": 4, "end": 7},
        "cat",
        None,
        {"mt_sha256": translation.sha256, "selected": selected.selected_span},
    )


class CliIdentityTests(unittest.TestCase):
    def test_shared_result_class_and_subprocess_cli(self) -> None:
        from candidate_runner import Backends as RunnerBackends

        self.assertIs(ContractCandidateResult, CandidateResult)
        self.assertIs(Backends, RunnerBackends)
        with tempfile.TemporaryDirectory() as directory:
            base = Path(directory).resolve()
            spec_path, identities_path, _, _ = make_spec(base)
            input_path = base / "input.jsonl"
            write_jsonl(input_path, [{"case_id": "CLI-1", "sentence": "El gato duerme.", "tap": {"surface": "gato", "start_utf16": 3, "end_utf16": 7}}])
            out = base / "out"
            script = """
import sys
sys.path.insert(0, "__BASE__")
from pathlib import Path
from candidate_cli import main
from candidate_contracts import Backends, CandidateResult, SpanSelection, Translation
from candidate_runner import sha256_text

def factory(spec, out_dir, identities):
    def mt(cases):
        return {row.case_id: Translation("The cat sleeps.", sha256_text("The cat sleeps."), {"mt_sha256": sha256_text("The cat sleeps.")}) for row, _ in cases}
    def result(row, selected, translation):
        return CandidateResult("OK", {"surface": "cat", "start": 4, "end": 7}, "cat", None, {"mt_sha256": translation.sha256})
    return Backends(
        select_span=lambda row: SpanSelection("TAP_ONLY", row.tap, True, "NO_CANDIDATE", 0),
        translate_batch=mt,
        native_extract=result,
        argmax_extract=result,
    )

raise SystemExit(main(["run", "--input", "__INPUT__", "--freeze-spec", "__SPEC__", "--out", "__OUT__"], backend_factory=factory, identities_path=Path("__IDENTITIES__")))
""".replace("__BASE__", str(base)).replace("__INPUT__", str(input_path)).replace("__SPEC__", str(spec_path)).replace("__OUT__", str(out)).replace("__IDENTITIES__", str(identities_path))
            completed = subprocess.run([sys.executable, "-c", script], cwd=str(BASE), capture_output=True, text=True)
            self.assertEqual(completed.returncode, 0, completed.stderr)
            self.assertIn("RUN_COMPLETE", completed.stdout)
            records = [json.loads(line) for line in (out / "predictions.jsonl").read_text(encoding="utf-8").splitlines()]
            self.assertEqual(records[0]["candidates"]["A"]["status"], "OK")
            self.assertEqual(records[0]["candidates"]["B"]["status"], "OK")
            self.assertIsNone(records[0]["candidates"]["A"]["error"])


class ULongestContractTests(unittest.TestCase):
    def test_accepted_select_longest_states(self) -> None:
        import sys

        mwe_dir = BASE.parent / "mwe-source-unit-01"
        if str(mwe_dir) not in sys.path:
            sys.path.insert(0, str(mwe_dir))
        try:
            import mwe_core
        except ImportError:
            self.skipTest("mwe_core test dependency unavailable")

        tap = {"surface": "gato", "start_utf16": 3, "end_utf16": 7}
        def candidate(start, end, count):
            sentence = "El gato duerme."
            return {
                "surface": sentence[start:end],
                "start_utf16": start,
                "end_utf16": end,
                "lexical_token_count": count,
            }

        cases = [
            ([], "TAP_ONLY"),
            ([candidate(0, 7, 2)], "EXPRESSION_SELECTED"),
            ([candidate(0, 7, 2), candidate(3, 7, 1)], "EXPRESSION_SELECTED"),
            ([candidate(0, 7, 2), candidate(3, 11, 2)], "AMBIGUOUS"),
        ]
        for candidates, expected in cases:
            selected = mwe_core.select_longest(candidates, tap)
            self.assertEqual(selected["status"], expected)
            status = mwe_core.candidate_status(candidates)
            selection = SpanSelection(selected["status"], selected["selected_span"], selected["selected_is_tap"], status, len(candidates))
            validate_selection(row("UL"), selection)
        # Directly assert the accepted unique-longest / MULTIPLE state.
        selected = mwe_core.select_longest([candidate(0, 7, 2), candidate(3, 7, 1)], tap)
        self.assertEqual(selected["status"], "EXPRESSION_SELECTED")
        self.assertEqual(mwe_core.candidate_status([candidate(0, 7, 2), candidate(3, 7, 1)]), "MULTIPLE")
        validate_selection(row("UL"), SpanSelection("EXPRESSION_SELECTED", selected["selected_span"], False, "MULTIPLE", 2))


class OnnxGuardTests(unittest.TestCase):
    def test_session_spy_blocks_invalid_inputs_before_run(self) -> None:
        try:
            import numpy as np
            import torch
        except ImportError:
            self.skipTest("torch/numpy test dependency unavailable")
        from adapters import VerifiedOnnxEmbeddingLoader

        class FakeTokenizer:
            cls_token_id = 101
            sep_token_id = 102
            def __init__(self, corrupt_ids=False, corrupt_mask=False):
                self.ids = {"a": 1, "b": 2, "c": 3, "d": 4, "e": 5}
                self.corrupt_ids = corrupt_ids
                self.corrupt_mask = corrupt_mask
            def tokenize(self, word):
                return [word]
            def convert_tokens_to_ids(self, piece):
                return self.ids[piece]
            def __call__(self, sent_batch, is_split_into_words, padding, truncation, return_tensors):
                self.asserted = (is_split_into_words, truncation)
                source = [self.ids[word] for word in sent_batch[0]]
                target = [self.ids[word] for word in sent_batch[1]]
                ids = [[101, *source, 102], [101, *target, 102, 0]]
                masks = [[1] * (len(source) + 2), [1] * (len(target) + 2) + [0]]
                if self.corrupt_ids:
                    ids[0][1] = 99
                if self.corrupt_mask:
                    masks[1][0] = 0
                return {
                    "input_ids": torch.tensor(ids),
                    "attention_mask": torch.tensor(masks),
                    "token_type_ids": torch.zeros(2, 5, dtype=torch.long),
                }

        class FakeSession:
            def __init__(self):
                self.calls = 0
            def run(self, output_names, feed):
                self.calls += 1
                return [np.zeros((2, 5, 4), dtype=np.float32)]

        for corrupt_ids, corrupt_mask in ((True, False), (False, True)):
            session = FakeSession()
            loader = VerifiedOnnxEmbeddingLoader(session, FakeTokenizer(corrupt_ids, corrupt_mask))
            with self.assertRaises(Exception):
                loader.get_embed_list([["a", "b", "c"], ["d", "e"]])
            self.assertEqual(session.calls, 0)
        session = FakeSession()
        loader = VerifiedOnnxEmbeddingLoader(session, FakeTokenizer())
        vectors = loader.get_embed_list([["a", "b", "c"], ["d", "e"]])
        self.assertEqual(session.calls, 1)
        self.assertEqual(tuple(vectors.shape), (2, 3, 4))
        self.assertIsNotNone(loader.last_model_input)


class OriginContractTests(unittest.TestCase):
    def test_normative_simalign_core_origin_contract(self) -> None:
        import importlib.util
        import shutil
        from types import SimpleNamespace

        from adapters import CODE_PATHS, assert_module_origin, verify_accepted_code
        from candidate_runner import enrich_freeze_manifest, load_trusted_identities

        normative = CODE_PATHS["simalign_core.py"].resolve()
        local_copy = (BASE.parent / "simalign-desktop-01/simalign_core.py").resolve()
        expected_hash = "cae79b3120b5dc0e2490993cb8d633549187f3d057bf90f411046900a548d080"
        self.assertNotEqual(normative, local_copy)
        self.assertEqual(__import__("hashlib").sha256(normative.read_bytes()).hexdigest(), expected_hash)
        identities = load_trusted_identities()
        self.assertEqual(identities["code"]["simalign_core.py"], expected_hash)
        self.assertTrue(verify_accepted_code(identities["code"]))
        # Preflight code inventory and runtime CODE_PATHS use the same normative file.
        manifest = enrich_freeze_manifest({}, BASE / "local-artifacts/freeze-spec.json")
        self.assertEqual(manifest["code"][str(normative)], expected_hash)
        # A module loaded from the normative file is accepted.
        spec = importlib.util.spec_from_file_location("normative_simalign_core", normative)
        self.assertIsNotNone(spec)
        self.assertIsNotNone(spec.loader)
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        assert_module_origin(module, normative)
        # An arbitrary copy with identical bytes/hash is rejected by origin.
        with tempfile.TemporaryDirectory() as directory:
            copy = Path(directory) / "simalign_core.py"
            shutil.copy2(normative, copy)
            self.assertEqual(__import__("hashlib").sha256(copy.read_bytes()).hexdigest(), expected_hash)
            with self.assertRaises(Exception):
                assert_module_origin(SimpleNamespace(__name__="arbitrary", __file__=str(copy)), normative)
        # The normative path with a changed expected hash is rejected.
        changed = dict(identities["code"])
        changed["simalign_core.py"] = "0" * 64
        with self.assertRaises(Exception):
            verify_accepted_code(changed)


class RelativePathRegressionTests(unittest.TestCase):
    def test_bergamot_paths_are_resolved_before_rendering(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            base = Path(directory).resolve()
            source = base / "config.yml"
            source.write_text(
                "models:\n  - old/model\nvocabs:\n  - old/vocab\n  - old/vocab\nshortlist:\n  - old/shortlist\n  - false\nbeam-size: 1\n",
                encoding="utf-8",
            )
            model = base / "model.bin"; model.write_bytes(b"model")
            vocab = base / "vocab.spm"; vocab.write_bytes(b"vocab")
            shortlist = base / "shortlist.bin"; shortlist.write_bytes(b"shortlist")
            probe = base / "probe"; probe.write_bytes(b"probe")
            work = base / "work"
            relative_probe = Path(os.path.relpath(probe, BASE))
            relative_work = Path(os.path.relpath(work, BASE))
            translator = adapters.BergamotTranslator(
                relative_probe, source, relative_work, model, vocab, shortlist
            )
            self.assertTrue(translator._probe.is_absolute())
            self.assertTrue(translator._work.is_absolute())
            self.assertTrue(translator._config.is_absolute())
            self.assertEqual(translator._probe, probe.resolve())
            self.assertEqual(translator._work, work.resolve())
            self.assertEqual(translator._config, (work / "config.yml").resolve())


class CliExitTests(unittest.TestCase):
    def test_completed_error_returns_one_and_preserves_artifacts(self) -> None:
        from candidate_cli import main
        from candidate_contracts import Backends

        with tempfile.TemporaryDirectory() as directory:
            base = Path(directory).resolve()
            spec_path, identities_path, _, _ = make_spec(base)
            input_path = base / "input.jsonl"
            write_jsonl(input_path, [{"case_id": "ERR-1", "sentence": "El gato duerme.", "tap": {"surface": "gato", "start_utf16": 3, "end_utf16": 7}}])
            out = base / "out"
            def factory(spec, output_dir, identities):
                return Backends(
                    select_span=lambda row: SpanSelection("TAP_ONLY", row.tap, True, "NO_CANDIDATE", 0),
                    translate_batch=lambda cases: {row.case_id: Translation("The cat sleeps.", sha256_text("The cat sleeps."), {"mt_sha256": sha256_text("The cat sleeps.")}) for row, _ in cases},
                    native_extract=lambda row, selected, translation: CandidateResult("ERROR", None, None, None, {"mt_sha256": translation.sha256}, {"code": "FAKE", "message": "error"}),
                    argmax_extract=lambda row, selected, translation: fake_result(row, selected, translation),
                )
            rc = main(["run", "--input", str(input_path), "--freeze-spec", str(spec_path), "--out", str(out)], backend_factory=factory, identities_path=identities_path)
            self.assertEqual(rc, 1)
            self.assertTrue((out / "predictions.jsonl").exists())
            self.assertTrue((out / "raw-evidence.jsonl").exists())
            self.assertTrue((out / "run-manifest.json").exists())

    def test_init_failure_returns_two(self) -> None:
        from candidate_cli import main

        with tempfile.TemporaryDirectory() as directory:
            base = Path(directory)
            spec_path, identities_path, _, _ = make_spec(base)
            rc = main([
                "preflight",
                "--input", str(base / "missing.jsonl"),
                "--freeze-spec", str(spec_path),
                "--out", str(base / "out"),
            ], identities_path=identities_path)
            self.assertEqual(rc, 2)


class InputTests(unittest.TestCase):
    def test_arbitrary_ids_and_utf16_offsets(self) -> None:
        values = [
            {"case_id": "SYN-001", "sentence": "El niño come pan.", "tap": {"surface": "niño", "start_utf16": 3, "end_utf16": 7}},
            {"case_id": "SYN-002", "sentence": "La casa 😀 azul.", "tap": {"surface": "casa", "start_utf16": 3, "end_utf16": 7}},
            {"case_id": "SYN-003", "sentence": "El niño lee.", "tap": {"surface": "niño", "start_utf16": 3, "end_utf16": 8}},
        ]
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "input.jsonl"
            write_jsonl(path, values)
            rows, digest = load_input(path)
        self.assertEqual(len(rows), 3)
        self.assertEqual([item.case_id for item in rows], ["SYN-001", "SYN-002", "SYN-003"])
        self.assertEqual(len(digest), 64)
        self.assertEqual(rows[2].tap["surface"], "niño")

    def test_arbitrary_count_is_not_hardcoded(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "input.jsonl"
            write_jsonl(path, [{"case_id": f"X-{i}", "sentence": "El gato duerme.", "tap": {"surface": "gato", "start_utf16": 3, "end_utf16": 7}} for i in range(3)])
            rows, _ = load_input(path)
            self.assertEqual(len(rows), 3)
            self.assertEqual([row.case_id for row in rows], ["X-0", "X-1", "X-2"])

    def test_duplicate_and_malformed_inputs_fail(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "input.jsonl"
            good = {"case_id": "DUP", "sentence": "El gato duerme.", "tap": {"surface": "gato", "start_utf16": 3, "end_utf16": 7}}
            write_jsonl(path, [good, good])
            with self.assertRaises(InputError):
                load_input(path)
            path.write_text('{"case_id": "BROKEN"\n', encoding="utf-8")
            with self.assertRaises(InputError):
                load_input(path)

    def test_control_and_reserved_case_ids_fail(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "input.jsonl"
            for case_id in ("__WARMUP__", "A\tB", "A\nB", "A\x00B"):
                write_jsonl(path, [{"case_id": case_id, "sentence": "El gato duerme.", "tap": {"surface": "gato", "start_utf16": 3, "end_utf16": 7}}])
                with self.assertRaises(InputError):
                    load_input(path)

    def test_utf16_surrogate_and_combining_boundaries(self) -> None:
        sentence = "A😀B"
        with self.assertRaises(InputError):
            validate_tap(sentence, {"surface": "😀", "start_utf16": 1, "end_utf16": 2})
        sentence = "an\u0303"
        with self.assertRaises(InputError):
            validate_tap(sentence, {"surface": "\u0303", "start_utf16": 1, "end_utf16": 2})
        validate_tap("El niño.", {"surface": "niño", "start_utf16": 3, "end_utf16": 7})
        validate_tap("a\u0303b", {"surface": "b", "start_utf16": 2, "end_utf16": 3})
        with self.assertRaises(InputError):
            validate_tap("x", {"surface": "x", "start_utf16": True, "end_utf16": 1})


class ConfigRenderTests(unittest.TestCase):
    def test_asset_paths_are_replaced_without_changing_other_settings(self) -> None:
        from adapters import render_bergamot_config

        with tempfile.TemporaryDirectory() as directory:
            source = Path(directory) / "config.yml"
            source.write_text(
                "models:\n  - old/model\n"
                "vocabs:\n  - old/vocab\n  - old/vocab\n"
                "shortlist:\n  - old/shortlist\n  - false\n"
                "beam-size: 1\n",
                encoding="utf-8",
            )
            target = render_bergamot_config(
                source,
                Path(directory) / "rendered.yml",
                Path("/assets/model"),
                Path("/assets/vocab"),
                Path("/assets/shortlist"),
            )
            text = target.read_text(encoding="utf-8")
            self.assertIn("- /assets/model", text)
            self.assertIn("- /assets/vocab", text)
            self.assertIn("- /assets/shortlist", text)
            self.assertIn("- false", text)
            self.assertIn("beam-size: 1", text)
            self.assertNotIn("old/", text)


class AssetTests(unittest.TestCase):
    def test_freeze_verification_and_relative_paths(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            spec_path, identities_path, _, identities = make_spec(Path(directory))
            spec = load_freeze_spec(spec_path)
            manifest = verify_freeze(spec, identities)
            self.assertEqual(manifest["bundle_bytes"], sum(item["bytes"] for item in manifest["bundle_inventory"]))
            self.assertTrue(all(item["runner_access"] == "read-only" for item in manifest["assets"].values()))

    def test_missing_and_mismatched_assets_fail_closed(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            spec_path, identities_path, spec, identities = make_spec(Path(directory))
            (Path(directory) / spec["assets"]["u_inventory"]["path"]).unlink()
            with self.assertRaises(AssetError):
                verify_freeze(load_freeze_spec(spec_path), identities)
            spec_path, identities_path, spec, identities = make_spec(Path(directory))
            (Path(directory) / spec["assets"]["u_inventory"]["path"]).write_bytes(b"changed")
            with self.assertRaises(AssetError):
                verify_freeze(load_freeze_spec(spec_path), identities)

    def test_public_identity_has_no_local_spec_hash(self) -> None:
        import json

        manifest = json.loads((BASE / "manifests/freeze-identities.json").read_text(encoding="utf-8"))
        self.assertNotIn("freeze_spec_sha256", manifest)

    def test_simultaneous_asset_and_local_spec_substitution_fails(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            spec_path, identities_path, spec, identities = make_spec(Path(directory))
            target = Path(directory) / spec["assets"]["u_inventory"]["path"]
            target.write_bytes(b"substituted asset with untrusted caller hash")
            spec["assets"]["u_inventory"]["sha256"] = "f" * 64
            spec["assets"]["u_inventory"]["bytes"] = target.stat().st_size
            spec_path.write_text(json.dumps(spec), encoding="utf-8")
            with self.assertRaises(AssetError):
                load_freeze_spec(spec_path)
            spec_path, identities_path, spec, identities = make_spec(Path(directory))
            target = Path(directory) / spec["assets"]["u_inventory"]["path"]
            target.write_bytes(b"substituted asset")
            with self.assertRaises(AssetError):
                verify_freeze(load_freeze_spec(spec_path), identities)

    def test_substitution_fails_before_backend_factory(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            spec_path, identities_path, spec, identities = make_spec(Path(directory))
            (Path(directory) / spec["assets"]["simalign_onnx"]["path"]).write_bytes(b"substituted")
            input_path = Path(directory) / "input.jsonl"
            write_jsonl(input_path, [{"case_id": "P", "sentence": "El gato duerme.", "tap": {"surface": "gato", "start_utf16": 3, "end_utf16": 7}}])
            with patch.object(adapters, "production_backends", side_effect=AssertionError("backend initialized")):
                with self.assertRaises(AssetError):
                    preflight(input_path, spec_path, Path(directory) / "out", identities_path)

    def test_missing_role_or_unknown_field_fails(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            spec_path, identities_path, spec, identities = make_spec(Path(directory))
            del spec["assets"]["u_inventory"]
            spec_path.write_text(json.dumps(spec), encoding="utf-8")
            with self.assertRaises(AssetError):
                load_freeze_spec(spec_path)
            spec_path, identities_path, spec, identities = make_spec(Path(directory))
            spec["assets"]["u_inventory"]["sha256"] = "0" * 64
            spec_path.write_text(json.dumps(spec), encoding="utf-8")
            with self.assertRaises(AssetError):
                load_freeze_spec(spec_path)


class RunnerTests(unittest.TestCase):
    def _backends(self, a_status: str = "OK", b_status: str = "OK", selector=None):
        return Backends(
            select_span=selector or FakeSelector(),
            translate_batch=FakeTranslator(),
            native_extract=lambda item, selected, translation: fake_result(item, selected, translation, a_status),
            argmax_extract=lambda item, selected, translation: fake_result(item, selected, translation, b_status),
        )

    def test_result_completeness_and_shared_mt(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            out = Path(directory)
            rows = [row("A"), row("B")]
            selector = FakeSelector({"A": "El gato"})
            backends = self._backends(selector=selector)
            manifest = evaluate(rows, "input-sha", backends, out, {"schema_version": "x"})
            records = [json.loads(line) for line in (out / "predictions.jsonl").read_text(encoding="utf-8").splitlines()]
            self.assertEqual(len(records), 2)
            self.assertEqual(manifest["cases"], 2)
            for record in records:
                self.assertIn("A", record["candidates"])
                self.assertIn("B", record["candidates"])
                self.assertEqual(record["candidates"]["A"]["mt_sha256"], record["candidates"]["B"]["mt_sha256"])
                self.assertTrue(record["shared_mt_identical"])
                self.assertEqual(record["status"], "OK")
                self.assertEqual(record["candidates"]["A"]["status"], "OK")
                self.assertEqual(record["candidates"]["B"]["status"], "OK")

    def test_selection_tap_containment_failure_is_preserved(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            bad = SpanSelection("EXPRESSION_SELECTED", {"surface": "gato", "start_utf16": 8, "end_utf16": 12}, False, "UNIQUE", 1)
            backends = self._backends(selector=lambda item: bad)
            manifest = evaluate([row("C")], "input-sha", backends, Path(directory), {"schema_version": "x"})
            record = json.loads((Path(directory) / "predictions.jsonl").read_text(encoding="utf-8"))
            self.assertEqual(record["status"], "ERROR")
            self.assertEqual(record["candidates"]["A"]["status"], "ERROR")
            self.assertEqual(record["candidates"]["B"]["status"], "ERROR")
            self.assertEqual(manifest["status_counts"], {"ERROR": 1})

    def test_abstain_and_error_behavior(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            abstain = self._backends(a_status="ABSTAIN")
            evaluate([row("D")], "input-sha", abstain, Path(directory), {"schema_version": "x"})
            record = json.loads((Path(directory) / "predictions.jsonl").read_text(encoding="utf-8"))
            self.assertEqual(record["status"], "ABSTAIN")
            self.assertEqual(record["candidates"]["A"]["status"], "ABSTAIN")
            self.assertEqual(record["candidates"]["B"]["status"], "OK")
            self.assertTrue(record["candidates"]["A"]["abstention_reason"])
        with tempfile.TemporaryDirectory() as directory:
            error = self._backends(b_status="ERROR")
            evaluate([row("E")], "input-sha", error, Path(directory), {"schema_version": "x"})
            record = json.loads((Path(directory) / "predictions.jsonl").read_text(encoding="utf-8"))
            self.assertEqual(record["status"], "ERROR")
            self.assertEqual(record["candidates"]["B"]["status"], "ERROR")
            self.assertEqual(record["candidates"]["B"]["error"]["code"], "FAKE_ERROR")
        with tempfile.TemporaryDirectory() as directory:
            def explode(item, selected, translation):
                raise RuntimeError("synthetic backend failure")
            backends = Backends(
                select_span=FakeSelector(),
                translate_batch=FakeTranslator(),
                native_extract=explode,
                argmax_extract=explode,
            )
            evaluate([row("F")], "input-sha", backends, Path(directory), {"schema_version": "x"})
            record = json.loads((Path(directory) / "predictions.jsonl").read_text(encoding="utf-8"))
            self.assertEqual(record["status"], "ERROR")
            self.assertEqual(record["candidates"]["A"]["error"]["code"], "NATIVE_ERROR")
            self.assertEqual(record["candidates"]["B"]["error"]["code"], "SIMALIGN_ERROR")

    def test_shared_mt_mismatch_is_rejected(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            def wrong_mt(item, selected, translation):
                return CandidateResult(
                    "OK",
                    {"surface": "cat", "start": 4, "end": 7},
                    "cat",
                    None,
                    {"mt_sha256": "0" * 64},
                )
            backends = Backends(
                select_span=FakeSelector(),
                translate_batch=FakeTranslator(),
                native_extract=lambda item, selected, translation: fake_result(item, selected, translation),
                argmax_extract=wrong_mt,
            )
            evaluate([row("G")], "input-sha", backends, Path(directory), {"schema_version": "x"})
            record = json.loads((Path(directory) / "predictions.jsonl").read_text(encoding="utf-8"))
            self.assertEqual(record["status"], "ERROR")
            self.assertEqual(record["candidates"]["B"]["error"]["code"], "SHARED_MT_MISMATCH")
            self.assertFalse(record["shared_mt_identical"])

    def test_preflight_does_not_need_backends(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            spec_path, identities_path, _, _ = make_spec(Path(directory))
            input_path = Path(directory) / "input.jsonl"
            write_jsonl(input_path, [{"case_id": "P", "sentence": "El gato duerme.", "tap": {"surface": "gato", "start_utf16": 3, "end_utf16": 7}}])
            result = preflight(input_path, spec_path, Path(directory) / "out", identities_path)
            self.assertEqual(result["input"]["records"], 1)
            self.assertTrue((Path(directory) / "out/freeze-manifest.json").exists())


class TargetContractTests(unittest.TestCase):
    def test_empty_bool_and_out_of_range_target_spans(self) -> None:
        with self.assertRaises(Exception):
            validate_target_span("The cat", {"surface": "", "start": 4, "end": 4})
        with self.assertRaises(Exception):
            validate_target_span("The cat", {"surface": "cat", "start": True, "end": 7})
        with self.assertRaises(Exception):
            validate_target_span("The cat", {"surface": "cat", "start": 4, "end": 999})
        self.assertEqual(validate_target_span("The cat", {"surface": "cat", "start": 4, "end": 7})["surface"], "cat")

    def test_malformed_target_is_per_candidate_error(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            def native_bad(item, selected, translation):
                return CandidateResult("OK", {"surface": "cat", "start": 999, "end": 1000}, "cat", None, {"mt_sha256": translation.sha256})
            backends = Backends(
                select_span=FakeSelector(),
                translate_batch=FakeTranslator(),
                native_extract=native_bad,
                argmax_extract=lambda item, selected, translation: fake_result(item, selected, translation),
            )
            evaluate([row("H")], "input-sha", backends, Path(directory), {"schema_version": "x"})
            record = json.loads((Path(directory) / "predictions.jsonl").read_text(encoding="utf-8"))
            self.assertEqual(record["status"], "ERROR")
            self.assertEqual(record["candidates"]["A"]["status"], "ERROR")
            self.assertEqual(record["candidates"]["B"]["status"], "OK")
            self.assertEqual(record["candidates"]["A"]["error"]["code"], "INVALID_TARGET_SPAN")


class ModelGuardTests(unittest.TestCase):
    def test_valid_and_invalid_model_input_arrays(self) -> None:
        ids = [[101, 1, 2, 102, 0], [101, 3, 4, 5, 102]]
        masks = [[1, 1, 1, 1, 0], [1, 1, 1, 1, 1]]
        types = [[0, 0, 0, 0, 0], [0, 0, 0, 0, 0]]
        evidence = validate_model_input_arrays(ids, masks, types, 2, 3)
        self.assertEqual(evidence["sequence_length"], 5)
        self.assertFalse(evidence["truncated"])
        with self.assertRaises(Exception):
            validate_bpe_lengths([], ["a"])
        with self.assertRaises(Exception):
            validate_bpe_lengths(["a"] * 511, ["b"])
        with self.assertRaises(Exception):
            validate_model_input_arrays(ids, [[1, 1, 1, 0, 0], masks[1]], types, 2, 3)
        with self.assertRaises(Exception):
            validate_model_input_arrays(ids[:1], masks, types, 2, 3)
        with self.assertRaises(Exception):
            validate_model_input_arrays(ids, masks, types, 2, 2)


class DependencyTests(unittest.TestCase):
    def test_code_identity_fails_closed(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "accepted.py"
            path.write_text("value = 1\n", encoding="utf-8")
            expected = __import__("hashlib").sha256(path.read_bytes()).hexdigest()
            with patch.dict(adapters.CODE_PATHS, {"accepted.py": path}, clear=True):
                self.assertEqual(adapters.verify_accepted_code({"accepted.py": expected}), {"accepted.py": str(path)})
                with self.assertRaises(Exception):
                    adapters.verify_accepted_code({"accepted.py": "0" * 64})
                with self.assertRaises(Exception):
                    adapters.verify_accepted_code({})

    def test_module_origin_mismatch_fails(self) -> None:
        from types import SimpleNamespace

        with tempfile.TemporaryDirectory() as directory:
            expected = Path(directory) / "expected.py"
            actual = Path(directory) / "actual.py"
            expected.write_text("x = 1\n", encoding="utf-8")
            actual.write_text("x = 1\n", encoding="utf-8")
            module = SimpleNamespace(__name__="synthetic", __file__=str(expected))
            adapters.assert_module_origin(module, expected)
            with self.assertRaises(Exception):
                adapters.assert_module_origin(module, actual)

    def test_runtime_lock_exact_versions(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            lock = Path(directory) / "requirements.lock"
            lock.write_text("PyYAML==6.0.4\nnumpy==1.26.4\n", encoding="utf-8")
            with patch("adapters.importlib.metadata.version", side_effect=lambda name: {"PyYAML": "6.0.4", "numpy": "1.26.4"}[name]):
                verified = adapters.verify_runtime_dependencies([lock])
            self.assertEqual(verified["pyyaml"], "6.0.4")
            with patch("adapters.importlib.metadata.version", side_effect=lambda name: "0"):
                with self.assertRaises(Exception):
                    adapters.verify_runtime_dependencies([lock])

    def test_tokenizer_bundle_paths_and_sensitive_extras(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            base = Path(directory)
            tokenizer = base / "tokenizer.json"
            config = base / "tokenizer_config.json"
            vocab = base / "vocab.txt"
            tokenizer.write_text("{}", encoding="utf-8")
            config.write_text("{}", encoding="utf-8")
            vocab.write_text("a\n", encoding="utf-8")
            self.assertEqual(adapters.verify_tokenizer_bundle(tokenizer, config, vocab), base.resolve())
            other = base / "other"
            other.mkdir()
            (other / "tokenizer.json").write_text("{}", encoding="utf-8")
            with self.assertRaises(Exception):
                adapters.verify_tokenizer_bundle(other / "tokenizer.json", config, vocab)
            (base / "added_tokens.json").write_text("{}", encoding="utf-8")
            with self.assertRaises(Exception):
                adapters.verify_tokenizer_bundle(tokenizer, config, vocab)

    def test_actual_model_config_identity(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            base = Path(directory)
            config = base / "config.json"
            config.write_text("{}", encoding="utf-8")
            trusted = {"simalign_config": {"sha256": __import__("hashlib").sha256(config.read_bytes()).hexdigest()}}
            self.assertEqual(adapters.verify_model_config(config, base, trusted), config.resolve())
            other = base / "other"
            other.mkdir()
            (other / "config.json").write_text("{}", encoding="utf-8")
            with self.assertRaises(Exception):
                adapters.verify_model_config(other / "config.json", base, trusted)
            with self.assertRaises(Exception):
                adapters.verify_model_config(config, base, {"simalign_config": {"sha256": "0" * 64}})

    def test_config_render_rejects_unauthorized_changes(self) -> None:
        source = "models:\n  - old/model\nvocabs:\n  - old/vocab\n  - old/vocab\nshortlist:\n  - old/short\n  - false\nbeam-size: 1\n"
        rendered = source.replace("old/model", "/assets/model").replace("old/vocab", "/assets/vocab").replace("old/short", "/assets/short")
        adapters.verify_config_render(source, rendered, Path("/assets/model"), Path("/assets/vocab"), Path("/assets/short"))
        with self.assertRaises(Exception):
            adapters.verify_config_render(source, rendered.replace("beam-size: 1", "beam-size: 2"), Path("/assets/model"), Path("/assets/vocab"), Path("/assets/short"))


class OutputGuardTests(unittest.TestCase):
    def test_preflight_rejects_existing_output_before_write(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            base = Path(directory).resolve()
            spec_path, identities_path, spec, _ = make_spec(base)
            asset = base / spec["assets"]["simalign_onnx"]["path"]
            before = asset.read_bytes()
            output = base / "existing-output"
            output.mkdir()
            (output / "asset-link").symlink_to(asset)
            input_path = base / "input.jsonl"
            write_jsonl(input_path, [{"case_id": "P", "sentence": "El gato duerme.", "tap": {"surface": "gato", "start_utf16": 3, "end_utf16": 7}}])
            with self.assertRaises(Exception):
                preflight(input_path, spec_path, output, identities_path)
            self.assertEqual(asset.read_bytes(), before)
            self.assertFalse((output / "freeze-manifest.json").exists())

    def test_output_must_not_overlap_input_or_assets(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            base = Path(directory)
            input_path = base / "input.jsonl"
            input_path.write_text("{}\n", encoding="utf-8")
            asset = base / "assets" / "model.bin"
            asset.parent.mkdir()
            asset.write_bytes(b"x")
            with self.assertRaises(Exception):
                validate_output_location(input_path, input_path, [asset])
            with self.assertRaises(Exception):
                validate_output_location(base, input_path, [asset])
            with self.assertRaises(Exception):
                validate_output_location(asset.parent, input_path, [asset])
            with self.assertRaises(Exception):
                validate_output_location(asset, input_path, [asset])
            freeze_spec = base / "freeze-spec.json"
            freeze_spec.write_text("{}", encoding="utf-8")
            identities = base / "identities.json"
            identities.write_text("{}", encoding="utf-8")
            with self.assertRaises(Exception):
                validate_output_location(freeze_spec, input_path, [asset], [freeze_spec, identities])
            with self.assertRaises(Exception):
                validate_output_location(identities, input_path, [asset], [freeze_spec, identities])
            validate_output_location(base / "out", input_path, [asset])
            existing = base / "existing"
            existing.mkdir()
            (existing / "link").symlink_to(asset)
            before = asset.read_bytes()
            with self.assertRaises(Exception):
                validate_output_location(existing, input_path, [asset])
            self.assertEqual(asset.read_bytes(), before)


if __name__ == "__main__":
    unittest.main(verbosity=2)
