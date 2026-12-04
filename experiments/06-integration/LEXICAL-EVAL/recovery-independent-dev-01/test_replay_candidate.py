#!/usr/bin/env python3
"""Executable synthetic tests for the Stage D paired replay.

No corpus, no model, no ONNX, no real SEMDEV-03 input. Every test builds a
complete sealed 240-row synthetic baseline and drives the actual orchestration
path (``replay_candidate.replay`` and the real CLI entry point) with hand-built
records, NPZ tensors and provider doubles only.
"""

from __future__ import annotations

import hashlib
import json
import math
import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import numpy as np

import replay_candidate as R

A = R.A


# ---------------------------------------------------------------------------
# Synthetic fixture
# ---------------------------------------------------------------------------

HIDDEN = A.HIDDEN_SIZE


def _tokens(surfaces: list[str]) -> list[dict[str, object]]:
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


def _vectors(matrix: list[list[float]]) -> tuple[np.ndarray, np.ndarray]:
    """Build float32 source/target vectors with the requested similarity matrix.

    Sources are the first orthonormal axes; each target carries the required
    cosine coefficients plus an optional orthogonal residual so it stays unit
    length. The adapter then recomputes the pinned ``(cos + 1) / 2`` matrix.
    """
    source_count = len(matrix)
    target_count = len(matrix[0])
    source = np.zeros((source_count, HIDDEN), dtype=np.float32)
    for index in range(source_count):
        source[index, index] = 1.0
    target = np.zeros((target_count, HIDDEN), dtype=np.float32)
    for column in range(target_count):
        coefficients = [2.0 * matrix[row][column] - 1.0 for row in range(source_count)]
        norm = sum(value * value for value in coefficients)
        if norm > 1.0:
            scale = math.sqrt(norm)
            coefficients = [value / scale for value in coefficients]
            norm = 1.0
        for row, value in enumerate(coefficients):
            target[column, row] = value
        residual = 1.0 - norm
        if residual > 1e-9:
            target[column, source_count + column] = math.sqrt(residual)
    return source, target


def _span(tokens: list[dict[str, object]], first: int, last: int) -> dict[str, object]:
    return {
        "surface": " ".join(str(tokens[index]["surface"]) for index in range(first, last + 1)),
        "start_utf16": tokens[first]["start_utf16"],
        "end_utf16": tokens[last]["end_utf16"],
    }


class Template:
    """One synthetic record: source/MT surfaces, similarity and tap."""

    def __init__(
        self,
        name: str,
        source_surfaces: list[str],
        target_surfaces: list[str],
        similarity: list[list[float]],
        tap: tuple[int, int],
        *,
        upstream_error: str | None = None,
    ) -> None:
        self.name = name
        self.source_surfaces = source_surfaces
        self.target_surfaces = target_surfaces
        self.similarity = similarity
        self.tap = tap
        self.upstream_error = upstream_error


def make_template(number: int) -> Template:
    """Return a unique, internally consistent template for ``number``."""
    suffix = f"{number:04d}"
    kind = number % 17
    if kind == 0:
        # Recovery gain: baseline links target 2 "dog" to source 1 "casa".
        # Target 1 "house" is unowned and recovers to source 1, making the
        # candidate span the contiguous "house dog".
        return Template(
            "gain",
            ["de", "casa", suffix],
            ["of", "house", "dog"],
            [
                [0.50, 0.50, 0.50],
                [0.50, 0.80, 0.95],
                [0.50, 0.50, 0.50],
            ],
            (1, 1),
        )
    if kind == 5:
        # ABSTAIN via a lexical gap: linked targets [0, 2] with a gap at 1.
        return Template(
            "gap",
            ["casa", "de", suffix],
            ["one", "gap", "two"],
            [
                [0.95, 0.50, 0.50],
                [0.50, 0.50, 0.95],
                [0.50, 0.95, 0.50],
            ],
            (0, 1),
        )
    if kind == 9:
        # Punctuation trimming on both sides around the lexical target.
        return Template(
            "trim",
            ["casa", "de", "la", suffix],
            [",", "house", "."],
            [
                [0.95, 0.50, 0.50],
                [0.50, 0.95, 0.50],
                [0.50, 0.50, 0.95],
                [0.50, 0.50, 0.50],
            ],
            (0, 2),
        )
    if kind == 13:
        # Upstream MT failure: no tensor file at all.
        return Template(
            "error-no-npz",
            ["el", "gato", suffix],
            [],
            [],
            (1, 1),
            upstream_error="MISSING_PROBE_RECORD",
        )
    if kind == 15:
        # Upstream failure after ONNX ran: only the partial feed tensors exist.
        return Template(
            "error-partial",
            ["la", "casa", "roja", suffix],
            ["the", "red", "house"],
            [],
            (1, 1),
            upstream_error="ALIGNMENT_OR_EXTRACTION_ERROR",
        )
    # Plain successful row: diagonal alignment, middle-word tap.
    return Template(
        "plain",
        ["el", "perro", "negro", suffix],
        ["the", "black", "dog"],
        [
            [0.95, 0.50, 0.50],
            [0.50, 0.95, 0.50],
            [0.50, 0.50, 0.95],
            [0.50, 0.50, 0.50],
        ],
        (1, 1),
    )


def _arrays_metadata(arrays: dict[str, np.ndarray]) -> dict[str, dict[str, object]]:
    return {
        name: {
            "shape": list(array.shape),
            "dtype": array.dtype.str,
            "sha256": hashlib.sha256(array.tobytes()).hexdigest(),
        }
        for name, array in arrays.items()
    }


def _feed_arrays(source_count: int, target_count: int) -> dict[str, np.ndarray]:
    width = max(source_count, target_count) + 2
    ids = np.zeros((2, width), dtype=np.int64)
    mask = np.zeros((2, width), dtype=np.int64)
    types = np.zeros((2, width), dtype=np.int64)
    for row, count, base in ((0, source_count, 10), (1, target_count, 20)):
        ids[row] = [101] + list(range(base, base + count)) + [102] + [0] * (width - count - 2)
        mask[row] = [1] * (count + 2) + [0] * (width - count - 2)
    return {
        "feed_input_ids": ids,
        "feed_attention_mask": mask,
        "feed_token_type_ids": types,
    }


def _arrays(
    source_vectors: np.ndarray, target_vectors: np.ndarray
) -> dict[str, np.ndarray]:
    source_count, target_count = source_vectors.shape[0], target_vectors.shape[0]
    width = max(source_count, target_count) + 2
    arrays = _feed_arrays(source_count, target_count)
    arrays["source_pre_slice"] = np.zeros((width, HIDDEN), dtype=np.float32)
    arrays["target_pre_slice"] = np.zeros((width, HIDDEN), dtype=np.float32)
    arrays["source_post_slice"] = source_vectors.astype(np.float32, copy=True)
    arrays["target_post_slice"] = target_vectors.astype(np.float32, copy=True)
    return arrays


def _encoded(mapping: list[int], width: int) -> list[object]:
    values: list[object] = [None, *mapping]
    values.extend([None] * (width - len(mapping) - 1))
    return values


def _base_row(case_id: str, sentence: str, tap: dict) -> dict:
    given_span = None
    return {
        "case_id": case_id,
        "sentence": sentence,
        "sentence_sha256": A.core.sha256_text(sentence),
        "tap": tap,
        "given_span": given_span,
        "input_mode": "tap_only",
        "input_record_sha256": hashlib.sha256(
            A.canonical_json({"case_id": case_id, "sentence": sentence, "tap": tap})
        ).hexdigest(),
        "model_input_sha256": A.core.model_input_sha256(
            {"given_span": given_span, "sentence": sentence, "tap": tap}
        ),
        "method": "inter",
        "source_policy": "U-LONGEST",
    }


def _selection(tokens, tap: tuple[int, int]) -> dict[str, object]:
    return {
        "status": "TAP_ONLY",
        "selected_span": _span(tokens, *tap),
        "selected_is_tap": True,
        "tap_token_indices": [tap[0], tap[1]],
        "candidate_count": 0,
        "candidates": [],
    }


def build_case(number: int, template: Template, tensor_dir: Path) -> dict[str, object]:
    """Build one internally consistent baseline row and its NPZ evidence."""
    case_id = f"SD03-{number:04d}"
    sentence = " ".join(template.source_surfaces)
    tokens = A.core.tokenize(sentence)
    if [token["surface"] for token in tokens] != template.source_surfaces:
        raise AssertionError(f"{template.name}: sentence/token drift")
    tap = _span(tokens, *template.tap)
    selection = _selection(tokens, template.tap)

    if template.upstream_error == "MISSING_PROBE_RECORD":
        row = _base_row(case_id, sentence, tap)
        row.update(
            {
                "source_selection": selection,
                "mt": {"status": "ERROR", "reason": template.upstream_error},
                "alignment": {"onnx_session_run_calls": 0},
                "extraction": {
                    "status": "ERROR",
                    "reason": template.upstream_error,
                    "target_span": None,
                    "primary_translation": None,
                },
            }
        )
        return row

    mt_text = " ".join(template.target_surfaces)
    target_tokens = A.core.tokenize(mt_text)
    if [token["surface"] for token in target_tokens] != template.target_surfaces:
        raise AssertionError(f"{template.name}: MT/token drift")
    source_map = list(range(len(tokens)))
    target_map = list(range(len(target_tokens)))
    width = max(len(source_map), len(target_map)) + 2
    row = _base_row(case_id, sentence, tap)
    row.update(
        {
            "source_selection": selection,
            "mt": {
                "status": "OK",
                "mt_text": mt_text,
                "mt_sha256": A.core.sha256_text(mt_text),
                "mt_provenance": "bergamot_probe.translation",
                "probe_line": number,
                "probe_line_sha256": A.core.sha256_text(mt_text),
            },
        }
    )

    if template.upstream_error == "ALIGNMENT_OR_EXTRACTION_ERROR":
        arrays = _feed_arrays(len(tokens), len(target_tokens))
        arrays["source_pre_slice"] = np.zeros((width, HIDDEN), dtype=np.float32)
        arrays["target_pre_slice"] = np.zeros((width, HIDDEN), dtype=np.float32)
        path = tensor_dir / f"{number:03d}.npz"
        with path.open("xb") as stream:
            np.savez(stream, **arrays)
        row["alignment"] = {
            "source_tokens": tokens,
            "target_tokens": target_tokens,
            "selected_source_indices": list(range(template.tap[0], template.tap[1] + 1)),
            "bpe_groups": [
                [[token["surface"]] for token in tokens],
                [[token["surface"]] for token in target_tokens],
            ],
            "bpe_to_word": [source_map, target_map],
            "encoded_word_ids": [
                _encoded(source_map, width),
                _encoded(target_map, width),
            ],
            "onnx_session_run_calls": 1,
            "tensors": {
                "path": f"tensors/{number:03d}.npz",
                "sha256": R.sha256_file(path),
                "arrays": _arrays_metadata(arrays),
            },
        }
        row["extraction"] = {
            "status": "ERROR",
            "reason": "ALIGNMENT_OR_EXTRACTION_ERROR",
            "detail": "synthetic unexpected ONNX output shape",
            "target_span": None,
            "primary_translation": None,
        }
        return row

    source_vectors, target_vectors = _vectors(template.similarity)
    arrays = _arrays(source_vectors, target_vectors)
    path = tensor_dir / f"{number:03d}.npz"
    with path.open("xb") as stream:
        np.savez(stream, **arrays)
    sim = A.similarity_matrix(arrays["source_post_slice"], arrays["target_post_slice"])
    pairs, links = A.mutual_argmax(
        sim, source_map, target_map, len(tokens), len(target_tokens)
    )
    selected = list(range(template.tap[0], template.tap[1] + 1))
    extraction = A.extract(mt_text, target_tokens, pairs, len(tokens), selected)
    row["alignment"] = {
        "source_tokens": tokens,
        "target_tokens": target_tokens,
        "selected_source_indices": selected,
        "bpe_groups": [
            [[token["surface"]] for token in tokens],
            [[token["surface"]] for token in target_tokens],
        ],
        "bpe_to_word": [source_map, target_map],
        "bpe_inter_pairs": links,
        "word_inter_pairs": pairs,
        "word_inter_pairs_sha256": A.pair_digest(pairs),
        "encoded_word_ids": [
            _encoded(source_map, width),
            _encoded(target_map, width),
        ],
        "onnx_session_run_calls": 1,
        "tensors": {
            "path": f"tensors/{number:03d}.npz",
            "sha256": R.sha256_file(path),
            "arrays": _arrays_metadata(arrays),
        },
    }
    row["extraction"] = extraction
    return row


def _seal(run_dir: Path) -> None:
    files = sorted(
        path
        for path in run_dir.rglob("*")
        if path.is_file() and path.name != "SHA256SUMS"
    )
    with (run_dir / "SHA256SUMS").open("x", encoding="utf-8") as stream:
        for path in files:
            stream.write(
                f"{R.sha256_file(path)}  {path.relative_to(run_dir).as_posix()}\n"
            )


def _resign(run_dir: Path) -> None:
    """Recompute the seal after a deliberate byte-level tamper."""
    files = sorted(
        path
        for path in run_dir.rglob("*")
        if path.is_file() and path.name != "SHA256SUMS"
    )
    (run_dir / "SHA256SUMS").write_text(
        "".join(
            f"{R.sha256_file(path)}  {path.relative_to(run_dir).as_posix()}\n"
            for path in files
        ),
        encoding="utf-8",
    )


def build_baseline(root: Path, tamper=None, post_seal=None) -> Path:
    """Write a complete sealed 240-row synthetic baseline run directory."""
    run_dir = root / "run"
    tensors = run_dir / "tensors"
    tensors.mkdir(parents=True)
    rows = [
        build_case(number, make_template(number), tensors)
        for number in range(1, R.EXPECTED_CASES + 1)
    ]
    if tamper is not None:
        tamper(rows, tensors, run_dir)
    (run_dir / "records.jsonl").write_bytes(
        b"".join(
            json.dumps(row, ensure_ascii=False, sort_keys=True, allow_nan=False).encode("utf-8")
            + b"\n"
            for row in rows
        )
    )
    counts = {"OK": 0, "ABSTAIN": 0, "ERROR": 0}
    calls = 0
    for row in rows:
        counts[row["extraction"]["status"]] += 1
        calls += row["alignment"]["onnx_session_run_calls"]
    summary = {
        "clean_room_certified": False,
        "cases": R.EXPECTED_CASES,
        "records": R.EXPECTED_CASES,
        "extraction_counts": counts,
        "probe": {"warmup_requests": 0, "retries": 0},
        "paired_alignment_calls": calls,
        "onnx_session_run_calls": calls,
        "onnx_session_run_cap": R.EXPECTED_CASES,
        "matching_replay_model_calls": 0,
    }
    (run_dir / "summary.json").write_text(
        json.dumps(summary, ensure_ascii=False, sort_keys=True) + "\n", encoding="utf-8"
    )
    _seal(run_dir)
    if post_seal is not None:
        post_seal(rows, tensors, run_dir)
    return run_dir


def synthetic_hash(records_path: Path) -> str:
    rows = [json.loads(line) for line in records_path.read_text().splitlines() if line]
    return A.input_aggregate_sha256(rows)


class Fixture:
    """A synthetic sealed baseline in a private-shaped temporary root."""

    def __init__(self, tamper=None, post_seal=None) -> None:
        self._temp = tempfile.TemporaryDirectory()
        self.root = Path(self._temp.name).resolve()
        self.run_dir = build_baseline(self.root, tamper=tamper, post_seal=post_seal)
        self.records = self.run_dir / "records.jsonl"
        self.tensors = self.run_dir / "tensors"
        self.expected = synthetic_hash(self.records)
        self.private = self.root / "artifacts" / "RECOVERY-INDEPENDENT-DEV-01"
        self.private.mkdir(parents=True, mode=0o700)
        self.output = self.private / "paired"
        # Synthetic evidence cannot carry the frozen SEMDEV-03 input hash or the
        # real private root, so tests substitute both module constants. The
        # production CLI has no such parameter and always checks the frozen
        # identity and the ignored artifacts directory.
        self._patches = [
            patch.object(R, "INPUT_SHA256", self.expected),
            patch.object(R, "PRIVATE", self.private),
        ]
        for item in self._patches:
            item.start()

    def close(self) -> None:
        for item in self._patches:
            item.stop()
        self._temp.cleanup()

    def replay(self, **kwargs):
        return R.replay(self.records, self.tensors, self.output, **kwargs)


def _read_rows(path: Path) -> list[dict]:
    return [json.loads(line) for line in path.read_text().splitlines()]


# ---------------------------------------------------------------------------
# R1.1 / R1.6: executable entry point in a clean process
# ---------------------------------------------------------------------------


CLEAN_ENV = {
    key: value
    for key, value in os.environ.items()
    if key not in {"PYTHONPATH", "PYTHONHOME"}
}


class CleanProcessCliTestCase(unittest.TestCase):
    def setUp(self) -> None:
        self._temp = tempfile.TemporaryDirectory()
        self.addCleanup(self._temp.cleanup)
        self.root = Path(self._temp.name).resolve()

    def test_cli_help_starts_without_pythonpath_or_test_path_hacks(self) -> None:
        result = subprocess.run(
            [sys.executable, "-B", str(R.HERE / "replay_candidate.py"), "--help"],
            cwd=self.root,
            env=CLEAN_ENV,
            capture_output=True,
            text=True,
            timeout=120,
        )
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("--records", result.stdout)
        self.assertIn("--tensors", result.stdout)
        self.assertIn("--output", result.stdout)
        self.assertNotIn("ModuleNotFoundError", result.stderr)

    def test_cli_reaches_the_phase_one_gate_in_a_clean_process(self) -> None:
        fixture = Fixture()
        self.addCleanup(fixture.close)
        # The production CLI writes only inside the worktree's ignored private
        # root, which the synthetic pipeline preparation creates. The fixture
        # patches ``R.PRIVATE`` in-process only, so the subprocess sees the real
        # path; read it from the frozen profile, which is never patched.
        private = R.IDENTITY.PRIVATE
        created = not private.exists()
        private.mkdir(parents=True, mode=0o700, exist_ok=True)
        if created:
            self.addCleanup(private.rmdir)
        output = private / "synthetic-cli-gate-probe"
        result = subprocess.run(
            [
                sys.executable,
                "-B",
                str(R.HERE / "replay_candidate.py"),
                "--records",
                str(fixture.records),
                "--tensors",
                str(fixture.tensors),
                "--output",
                str(output),
            ],
            cwd=self.root,
            env=CLEAN_ENV,
            capture_output=True,
            text=True,
            timeout=300,
        )
        # The production CLI pins the frozen SEMDEV-03 input identity, so a
        # synthetic baseline must stop in Phase 1 before creating any output.
        # This proves the real CLI loads the designated adapter and reaches the
        # baseline gate with no test-side path help.
        self.assertEqual(result.returncode, 1, result.stderr)
        self.assertIn("input aggregate", result.stderr)
        self.assertNotIn("ModuleNotFoundError", result.stderr)
        self.assertFalse(output.exists())

    def test_designated_adapter_load_in_a_clean_process(self) -> None:
        driver = self.root / "driver.py"
        driver.write_text(
            "import importlib.util, sys\n"
            "from pathlib import Path\n"
            "spec = importlib.util.spec_from_file_location('replay_candidate', sys.argv[1])\n"
            "module = importlib.util.module_from_spec(spec)\n"
            "sys.modules['replay_candidate'] = module\n"
            "spec.loader.exec_module(module)\n"
            "print(module.A.__file__)\n"
            "print(module.ADAPTER_MODULE_NAME)\n",
            encoding="utf-8",
        )
        result = subprocess.run(
            [sys.executable, "-B", str(driver), str(R.HERE / "replay_candidate.py")],
            cwd=self.root,
            env=CLEAN_ENV,
            capture_output=True,
            text=True,
            timeout=120,
        )
        self.assertEqual(result.returncode, 0, result.stderr)
        lines = result.stdout.strip().splitlines()
        self.assertEqual(lines[0], str(R.ADAPTER_PATH))
        self.assertEqual(lines[1], R.ADAPTER_MODULE_NAME)

    def test_foreign_adapter_module_cannot_stand_in(self) -> None:
        decoy = self.root / "adapter.py"
        decoy.write_text("RAISED = True\n", encoding="utf-8")
        driver = self.root / "decoy_driver.py"
        driver.write_text(
            "import importlib.util, sys\n"
            "spec = importlib.util.spec_from_file_location('replay_candidate', sys.argv[1])\n"
            "module = importlib.util.module_from_spec(spec)\n"
            "sys.modules['replay_candidate'] = module\n"
            "spec.loader.exec_module(module)\n"
            "print(module.A.__file__)\n",
            encoding="utf-8",
        )
        result = subprocess.run(
            [sys.executable, "-B", str(driver), str(R.HERE / "replay_candidate.py")],
            cwd=self.root,
            env={**CLEAN_ENV, "PYTHONPATH": str(self.root)},
            capture_output=True,
            text=True,
            timeout=120,
        )
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(result.stdout.strip(), str(R.ADAPTER_PATH))
        self.assertNotEqual(result.stdout.strip(), str(decoy))

    def test_adapter_is_loaded_from_the_designated_research_directory(self) -> None:
        self.assertEqual(R.A.__file__, str(R.ADAPTER_PATH))
        self.assertEqual(
            R.ADAPTER_PATH,
            R.HERE.parent / "semdev-unowned-target-recovery-01" / "adapter.py",
        )
        self.assertNotEqual(R.ADAPTER_MODULE_NAME, "adapter")


# ---------------------------------------------------------------------------
# R1.2 / R1.3 / R1.4: complete baseline, phases, evidence
# ---------------------------------------------------------------------------


class CompleteReplayTestCase(unittest.TestCase):
    def setUp(self) -> None:
        self.fixture = Fixture()
        self.addCleanup(self.fixture.close)

    def replay(self) -> dict:
        return self.fixture.replay()

    def test_complete_successful_paired_replay(self) -> None:
        manifest = self.replay()
        self.assertEqual(manifest["rows"], 240)
        self.assertEqual(manifest["baseline"]["validated_rows"], 240)
        self.assertTrue(manifest["baseline"]["complete"])
        self.assertFalse(manifest["provider_injected"])
        self.assertEqual(
            manifest["inference"],
            {
                "bergamot_calls": 0,
                "onnx_sessions": 0,
                "models_loaded": 0,
                "source": "saved baseline vectors only",
            },
        )
        rows = _read_rows(self.fixture.output / "paired-records.jsonl")
        self.assertEqual(len(rows), 240)
        self.assertEqual(
            [row["case_id"] for row in rows],
            [f"SD03-{index:04d}" for index in range(1, 241)],
        )
        self.assertEqual(
            sum(row["upstream_failure"] for row in rows),
            manifest["counts"]["upstream_failures"],
        )

    def test_complete_paired_output_carries_actual_translations_and_extractions(self) -> None:
        self.replay()
        rows = {row["case_id"]: row for row in _read_rows(self.fixture.output / "paired-records.jsonl")}
        gain = rows["SD03-0017"]
        self.assertEqual(gain["sentence"], "de casa 0017")
        self.assertEqual(gain["mt_text"], "of house dog")
        self.assertEqual(gain["baseline_primary_translation"], "dog")
        self.assertEqual(gain["candidate_primary_translation"], "house dog")
        self.assertEqual(gain["added_edges"], [[1, 1]])
        self.assertEqual(gain["baseline_word_pairs"], [[0, 0], [1, 2]])
        self.assertEqual(gain["candidate_word_pairs"], [[0, 0], [1, 1], [1, 2]])
        self.assertEqual(gain["baseline_target_span"], {"surface": "dog", "start": 9, "end": 12})
        self.assertEqual(
            gain["candidate_target_span"], {"surface": "house dog", "start": 3, "end": 12}
        )
        self.assertIn("linked_target_indices", gain["baseline_extraction"])
        self.assertIn("retained_target_indices", gain["candidate_extraction"])
        self.assertTrue(gain["changed_primary"])
        audit = {row["target_word"]: row for row in gain["recovery_audit"]}
        self.assertEqual(audit[1]["status"], "ADDED")
        self.assertEqual(audit[1]["source_word"], 1)
        self.assertEqual(
            audit[1]["pieces"][0]["max_cosine_kind"],
            "transformed_simalign_similarity",
        )
        self.assertEqual(
            gain["input"]["sentence_sha256"], A.core.sha256_text("de casa 0017")
        )
        self.assertEqual(gain["source_selection"]["status"], "TAP_ONLY")
        self.assertEqual(gain["selected_source_indices"], [1])

        trim = rows["SD03-0009"]
        self.assertEqual(trim["baseline_status"], "OK")
        self.assertEqual(trim["baseline_primary_translation"], "house")
        self.assertEqual(trim["baseline_extraction"]["linked_target_indices"], [0, 1, 2])
        self.assertEqual(trim["baseline_extraction"]["retained_target_indices"], [1])
        self.assertEqual(
            trim["baseline_extraction"]["trimmed_leading_punctuation_indices"], [0]
        )
        self.assertEqual(
            trim["baseline_extraction"]["trimmed_trailing_punctuation_indices"], [2]
        )
        self.assertIsNone(trim["baseline_extraction"]["abstention_reason"])

    def test_upstream_error_without_npz_is_preserved_in_both_configurations(self) -> None:
        manifest = self.replay()
        rows = {row["case_id"]: row for row in _read_rows(self.fixture.output / "paired-records.jsonl")}
        failure = rows["SD03-0013"]
        self.assertTrue(failure["upstream_failure"])
        self.assertEqual(failure["baseline_status"], "ERROR")
        self.assertEqual(failure["candidate_status"], "ERROR")
        self.assertEqual(failure["baseline_reason"], "MISSING_PROBE_RECORD")
        self.assertEqual(failure["candidate_reason"], "MISSING_PROBE_RECORD")
        self.assertEqual(
            failure["baseline_extraction"]["reason"], "MISSING_PROBE_RECORD"
        )
        self.assertEqual(
            failure["candidate_extraction"]["reason"], "MISSING_PROBE_RECORD"
        )
        self.assertEqual(failure["added_edges"], [])
        self.assertEqual(failure["recovery_audit"], [])
        self.assertFalse(failure["changed_status"])
        self.assertFalse(failure["changed_primary"])
        self.assertFalse((self.fixture.tensors / "013.npz").exists())
        self.assertEqual(manifest["counts"]["upstream_failures"], 28)
        self.assertEqual(
            manifest["baseline"]["upstream_failure_reasons"],
            {"ALIGNMENT_OR_EXTRACTION_ERROR": 14, "MISSING_PROBE_RECORD": 14},
        )

    def test_partial_error_tensors_are_validated_against_their_identity(self) -> None:
        manifest = self.replay()
        rows = {row["case_id"]: row for row in _read_rows(self.fixture.output / "paired-records.jsonl")}
        failure = rows["SD03-0015"]
        self.assertTrue(failure["upstream_failure"])
        self.assertEqual(failure["baseline_reason"], "ALIGNMENT_OR_EXTRACTION_ERROR")
        self.assertEqual(failure["candidate_status"], "ERROR")
        self.assertTrue((self.fixture.tensors / "015.npz").exists())
        self.assertEqual(manifest["rows"], 240)

    def test_output_is_sealed_and_private(self) -> None:
        self.replay()
        output = self.fixture.output
        self.assertEqual(output.stat().st_mode & 0o777, 0o700)
        listed = {}
        for line in (output / "SHA256SUMS").read_text().splitlines():
            digest, name = line.split("  ", 1)
            listed[name] = digest
        self.assertEqual(set(listed), {"paired-records.jsonl", "paired-summary.json"})
        for name, digest in listed.items():
            self.assertEqual(R.sha256_file(output / name), digest)
        manifest = json.loads((output / "paired-summary.json").read_text())
        self.assertEqual(manifest["schema"], R.SCHEMA)
        self.assertTrue(manifest["evidence"]["text_bearing"])
        self.assertEqual(manifest["evidence"]["rows"], 240)
        self.assertEqual(
            manifest["evidence"]["paired_records_sha256"],
            listed["paired-records.jsonl"],
        )

    def test_existing_output_is_not_overwritten(self) -> None:
        output = self.fixture.output
        output.mkdir()
        preserved = output / "existing.txt"
        preserved.write_text("preserved", encoding="utf-8")
        with self.assertRaisesRegex(R.ReplayError, "output already exists"):
            self.replay()
        self.assertEqual(preserved.read_text(), "preserved")
        self.assertEqual(list(output.iterdir()), [preserved])


# ---------------------------------------------------------------------------
# R1.2 / R1.6: phase ordering and late failures
# ---------------------------------------------------------------------------


class PhaseOrderingTestCase(unittest.TestCase):
    def fixture(self, tamper=None, post_seal=None) -> Fixture:
        fixture = Fixture(tamper=tamper, post_seal=post_seal)
        self.addCleanup(fixture.close)
        return fixture

    def assert_zero_recovery(self, fixture: Fixture, message: str) -> None:
        calls: list[tuple] = []

        def counted(*args, **kwargs):
            calls.append((args, kwargs))
            raise AssertionError("Recovery was called before the baseline passed")

        with patch.object(R.A, "recover_unowned_targets", side_effect=counted):
            with self.assertRaises(R.ReplayError) as caught:
                fixture.replay()
        self.assertIn(message, str(caught.exception))
        self.assertEqual(calls, [], "Recovery ran despite a Phase 1 failure")
        self.assertFalse(fixture.output.exists())

    def test_late_corrupt_tensor_blocks_before_recovery(self) -> None:
        def post_seal(rows, tensors, run_dir):
            path = tensors / "238.npz"
            data = bytearray(path.read_bytes())
            data[0] ^= 0xFF
            path.write_bytes(bytes(data))

        self.assert_zero_recovery(
            self.fixture(post_seal=post_seal), "sealed payload hash mismatch"
        )

    def test_late_tensor_identity_mismatch_blocks_before_recovery(self) -> None:
        def post_seal(rows, tensors, run_dir):
            path = tensors / "238.npz"
            data = bytearray(path.read_bytes())
            data[-1] ^= 0xFF
            path.write_bytes(bytes(data))
            _resign(run_dir)

        self.assert_zero_recovery(
            self.fixture(post_seal=post_seal), "tensor file hash mismatch"
        )

    def test_late_mismatched_bpe_links_block_before_recovery(self) -> None:
        def tamper(rows, tensors, run_dir):
            links = rows[237]["alignment"]["bpe_inter_pairs"]
            links[0], links[-1] = links[-1], links[0]

        self.assert_zero_recovery(self.fixture(tamper), "BPE links do not replay")

    def test_late_mismatched_extraction_offsets_block_before_recovery(self) -> None:
        def tamper(rows, tensors, run_dir):
            rows[237]["extraction"]["target_span"]["start"] += 1

        self.assert_zero_recovery(self.fixture(tamper), "saved extraction")

    def test_late_mismatched_extraction_indices_block_before_recovery(self) -> None:
        def tamper(rows, tensors, run_dir):
            rows[237]["extraction"]["retained_target_indices"] = []

        self.assert_zero_recovery(self.fixture(tamper), "saved extraction")

    def test_late_mismatched_word_pairs_block_before_recovery(self) -> None:
        def tamper(rows, tensors, run_dir):
            row = rows[237]
            row["alignment"]["word_inter_pairs"] = [[0, 0]]
            row["alignment"]["word_inter_pairs_sha256"] = A.pair_digest([[0, 0]])

        self.assert_zero_recovery(self.fixture(tamper), "saved word pairs")

    def test_malformed_selected_indices_through_replay_are_rejected(self) -> None:
        def tamper(rows, tensors, run_dir):
            rows[0]["alignment"]["selected_source_indices"] = [True]

        self.assert_zero_recovery(
            self.fixture(tamper), "selected source index must be an integer"
        )

    def test_missing_last_row_blocks_replay(self) -> None:
        def drop_last(rows, tensors, run_dir):
            rows.pop()

        fixture = self.fixture(drop_last)
        with self.assertRaisesRegex(R.ReplayError, "expected 240"):
            fixture.replay()

    def test_fatal_error_marker_blocks_replay(self) -> None:
        def fatal(rows, tensors, run_dir):
            (run_dir / "fatal-error.json").write_text('{"type": "x"}', encoding="utf-8")

        fixture = self.fixture(fatal)
        with patch.object(R.A, "recover_unowned_targets") as recovery:
            with self.assertRaisesRegex(R.ReplayError, "fatally interrupted"):
                fixture.replay()
        recovery.assert_not_called()

    def test_unsealed_tensor_blocks_replay(self) -> None:
        def post_seal(rows, tensors, run_dir):
            (tensors / "999.npz").write_bytes(b"unsealed tensor")

        fixture = self.fixture(post_seal=post_seal)
        with self.assertRaisesRegex(R.ReplayError, "unsealed tensor files"):
            fixture.replay()

    def test_posthoc_unsealed_non_tensor_is_ignored_and_recorded(self) -> None:
        def post_seal(rows, tensors, run_dir):
            (run_dir / "scoring-view.jsonl").write_bytes(b'{"case_id": "x"}\n')

        fixture = self.fixture(post_seal=post_seal)
        manifest = fixture.replay()
        self.assertEqual(manifest["baseline"]["unsealed_extras"], ["scoring-view.jsonl"])

    def test_sealed_payload_is_required_to_exist(self) -> None:
        def post_seal(rows, tensors, run_dir):
            (run_dir / "summary.json").unlink()

        fixture = self.fixture(post_seal=post_seal)
        with self.assertRaisesRegex(R.ReplayError, "sealed file is missing"):
            fixture.replay()

    def test_seal_without_records_is_rejected(self) -> None:
        def post_seal(rows, tensors, run_dir):
            lines = [
                line
                for line in (run_dir / "SHA256SUMS").read_text().splitlines()
                if not line.endswith("records.jsonl")
            ]
            (run_dir / "SHA256SUMS").write_text("\n".join(lines) + "\n", encoding="utf-8")

        fixture = self.fixture(post_seal=post_seal)
        with self.assertRaisesRegex(R.ReplayError, "does not cover records.jsonl"):
            fixture.replay()

    def test_missing_tensor_directory_is_rejected(self) -> None:
        fixture = self.fixture()
        missing = fixture.root / "elsewhere"
        with self.assertRaisesRegex(R.ReplayError, "tensors directory"):
            R.replay(fixture.records, missing, fixture.output)

    def test_successful_row_with_missing_tensor_blocks_replay(self) -> None:
        def tamper(rows, tensors, run_dir):
            (tensors / "238.npz").unlink()

        fixture = self.fixture(tamper)
        with self.assertRaisesRegex(R.ReplayError, "not covered by SHA256SUMS"):
            fixture.replay()

    def test_error_row_with_corrupt_partial_tensor_blocks_replay(self) -> None:
        def post_seal(rows, tensors, run_dir):
            path = tensors / "015.npz"
            data = bytearray(path.read_bytes())
            data[0] ^= 0xFF
            path.write_bytes(bytes(data))

        fixture = self.fixture(post_seal=post_seal)
        with patch.object(R.A, "recover_unowned_targets") as recovery:
            with self.assertRaisesRegex(R.ReplayError, "sealed payload hash mismatch"):
                fixture.replay()
        recovery.assert_not_called()


# ---------------------------------------------------------------------------
# R1.5 / R1.6: exact extractor origin and adapter contract
# ---------------------------------------------------------------------------


class ExtractorOriginTestCase(unittest.TestCase):
    def test_same_hash_copy_at_the_wrong_path_is_rejected_before_execution(self) -> None:
        with tempfile.TemporaryDirectory() as name:
            root = Path(name).resolve()
            copy = root / "simalign_core.py"
            copy.write_bytes(A.EXTRACTOR_PATH.read_bytes())
            marker = root / "executed.marker"
            self.assertEqual(
                hashlib.sha256(copy.read_bytes()).hexdigest(), A.EXTRACTOR_SHA256
            )
            with self.assertRaises(A.EvidenceError) as caught:
                A.load_extractor(copy, "simalign_core_wrong_origin")
            self.assertIn("not the designated source", str(caught.exception))
            self.assertNotIn("simalign_core_wrong_origin", sys.modules)
            self.assertFalse(marker.exists())
            self.assertEqual(A.core.__file__, str(A.EXTRACTOR_PATH))

    def test_designated_extractor_module_name_is_private(self) -> None:
        self.assertEqual(
            A.EXTRACTOR_MODULE_NAME, "simalign_core_verified_by_adapter"
        )


class ActualAdapterPathTestCase(unittest.TestCase):
    def tokens(self, *surfaces: str) -> list[dict[str, object]]:
        return _tokens(list(surfaces))

    def test_bool_selected_index_is_rejected_by_the_extractor_path(self) -> None:
        for selected in ([True], [0, False], [0.0], [-1], [2], [0, 0]):
            with self.subTest(selected=selected):
                with self.assertRaises(A.EvidenceError):
                    A.extract(
                        "of house", self.tokens("of", "house"), [[0, 0]], 2, selected
                    )

    def test_valid_selection_still_extracts(self) -> None:
        result = A.extract(
            "of house", self.tokens("of", "house"), [[0, 0], [0, 1]], 1, [0]
        )
        self.assertEqual(result["status"], "OK")
        self.assertEqual(result["primary_translation"], "of house")

    def test_malformed_word_map_indices_are_rejected(self) -> None:
        for mapping in ([-1], [1], [True], ["0"], [0.0], []):
            with self.subTest(mapping=mapping):
                with self.assertRaises(A.EvidenceError):
                    A.validate_word_map(mapping, 1, "test")

    def test_replay_refuses_a_provider(self) -> None:
        with tempfile.TemporaryDirectory() as name:
            root = Path(name).resolve()
            (root / "tensors").mkdir()
            (root / "records.jsonl").write_text("", encoding="utf-8")
            with self.assertRaisesRegex(R.ReplayError, "provider"):
                R.replay(
                    root / "records.jsonl",
                    root / "tensors",
                    root / "out",
                    provider=object(),
                )


# ---------------------------------------------------------------------------
# Pinned identities retained from the previous suite
# ---------------------------------------------------------------------------


class IdentityTestCase(unittest.TestCase):
    def test_pinned_identity_constants(self) -> None:
        self.assertEqual(R.EXPECTED_CASES, 240)
        self.assertEqual(R.CASE_ID_PREFIX, "SD03-")
        self.assertEqual(
            R.INPUT_SHA256,
            "00c310854befcc98915b7fb85b30d8929ac227c3fe7f930e0f23ffd9b5b8b1bc",
        )

    def test_out_of_sequence_case_ids_are_rejected(self) -> None:
        with tempfile.TemporaryDirectory() as name:
            root = Path(name).resolve()
            lines = [
                json.dumps(
                    {"case_id": f"SD03-{index:04d}", "extraction": {"status": "OK"}}
                )
                for index in range(1, 241)
            ]
            lines[10] = json.dumps(
                {"case_id": "SD01-0011", "extraction": {"status": "OK"}}
            )
            path = root / "records.jsonl"
            path.write_text("\n".join(lines) + "\n", encoding="utf-8")
            with self.assertRaisesRegex(R.ReplayError, "out of sequence"):
                R.read_baseline_rows(path)


if __name__ == "__main__":
    unittest.main(verbosity=2)
