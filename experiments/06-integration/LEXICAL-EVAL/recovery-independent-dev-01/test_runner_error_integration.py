#!/usr/bin/env python3
"""R2 integration: real runner ERROR evidence through the complete replay path.

Drives ``run_semdev.run_batch`` with its existing synthetic provider doubles so
the real runner persists malformed-feed diagnostic NPZ archives before it
validates them. The resulting sealed 240-row baseline is then passed unchanged
through ``replay_candidate.replay``.

No model, ONNX session, corpus, gold or SEMDEV-03 prediction is involved.
"""

from __future__ import annotations

import hashlib
import json
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import numpy as np

import replay_candidate as R
import run_semdev as run

sys.path.insert(0, str(Path(__file__).resolve().parent))
import test_run_semdev as doubles  # noqa: E402

A = R.A

# Pre-validation defects the runner's own synthetic tests already cover. Every
# one ends in ALIGNMENT_OR_EXTRACTION_ERROR after (partial) persistence.
MALFORMED_KINDS = (
    "mask",
    "shape",
    "dtype",
    "count",
    "input_ids",
    "token_types",
    "overlength",
)
MARKER = {
    "mask": "maskdefect",
    "shape": "shapedefect",
    "dtype": "dtypedefect",
    "count": "countdefect",
    "input_ids": "idsdefect",
    "token_types": "typesdefect",
    "overlength": "lengthdefect",
}
ERROR_REASON = "ALIGNMENT_OR_EXTRACTION_ERROR"


class FastEncoded(dict):
    """Dict-shaped tokenizer output that also reports fast word IDs."""

    is_fast = True

    def __init__(self, values: dict, word_ids: list[list[object]]) -> None:
        super().__init__(values)
        self._word_ids = word_ids

    def word_ids(self, side: int) -> list[object]:
        return self._word_ids[side]


class RunnerTokenizer(doubles.FakeTokenizer):
    """Synthetic fast tokenizer with optional pre-validation feed defects."""

    def __init__(self, defects: dict[str, str]) -> None:
        self.defects = defects

    def tokenize(self, word):
        if "overlength" in self.defects.values() and word == MARKER["overlength"]:
            return [word] * 512
        return super().tokenize(word)

    def __call__(self, batch, **options):
        values = super().__call__(batch, **options)
        width = int(values["input_ids"].shape[1])
        word_ids: list[list[object]] = []
        for side in batch:
            ids: list[object] = [None]
            for index, word in enumerate(side):
                ids.extend([index] * len(self.tokenize(word)))
            ids.append(None)
            ids.extend([None] * (width - len(ids)))
            word_ids.append(ids)
        flat = [word for side in batch for word in side]
        for marker, kind in self.defects.items():
            if marker not in flat:
                continue
            if kind == "mask":
                values["attention_mask"][1, 3] = 257
            elif kind == "shape":
                values["input_ids"] = values["input_ids"][:1]
            elif kind == "dtype":
                values["token_type_ids"] = values["token_type_ids"].float()
            elif kind == "count":
                values["attention_mask"][1, 2] = 0
            elif kind == "input_ids":
                values["input_ids"][0, 0] = run.VOCAB_SIZE
            elif kind == "token_types":
                values["token_type_ids"][0, 0] = -1
        return FastEncoded(values, word_ids)


class ProductionShapedSession(doubles.FakeSession):
    """The runner's synthetic session widened to the frozen 768 dimensions.

    Same construction as ``doubles.FakeSession``: each active position carries a
    single activated axis derived from its position, so source and target token
    ``k`` align on the diagonal and the saved extraction is realistic.
    """

    def run(self, names, feed):
        self.feeds.append({name: tensor.copy() for name, tensor in feed.items()})
        result = np.zeros((*feed["input_ids"].shape, A.HIDDEN_SIZE), dtype=np.float32)
        for row in result:
            for position in range(1, len(row)):
                row[position, (position - 1) % (A.HIDDEN_SIZE - 1) + 1] = 1.0
        return [result]


def pinned_module(name: str, role: str):
    """Reuse an already verified pin, or load it exactly as the runner does.

    ``test_run_semdev`` loads the same pins in its own class setup; a combined
    discovery run must not treat that verified module as an unverified preload.
    """
    existing = sys.modules.get(name)
    if existing is not None:
        expected = str(run.PINS[role].path)
        if getattr(existing, "__file__", None) != expected:
            raise AssertionError(f"{name}: unexpected preloaded origin")
        return existing
    return run.load_pinned(name, role)


def canonical_input_bytes(rows: list[dict]) -> bytes:
    """Serialise input exactly like the frozen Stage A input lines."""
    return b"".join(A.canonical_json(row) + b"\n" for row in rows)


def _inventory(mwe, root: Path):
    path = root / "runner-inventory.json"
    path.write_bytes(
        run.json_bytes(
            {
                "schema_version": "mwe-source-inventory-v1",
                "entries": [],
                "sequences": [],
            }
        )
    )
    return mwe.InventoryIndex(*mwe.load_inventory(path))


def read_rows(path: Path) -> list[dict]:
    return [json.loads(line) for line in path.read_text().splitlines() if line]


def build_runner_baseline(root: Path) -> dict:
    """Run the actual orchestration over 240 synthetic cases and seal it."""
    mwe = pinned_module("mwe_core", "mwe_core")
    core = pinned_module("simalign_core", "simalign_core")
    adapter = pinned_module("run_bergamot", "bergamot_adapter")

    rows: list[dict] = []
    kinds: dict[int, str] = {}
    for index in range(1, 241):
        if index <= len(MALFORMED_KINDS):
            kind = MALFORMED_KINDS[index - 1]
            kinds[index] = kind
            sentence = f"🐝 limones {MARKER[kind]} {index:04d} lejos"
        else:
            sentence = f"🐝 limones {index:04d} lejos"
        rows.append(doubles.input_row(case_id=f"SD03-{index:04d}", sentence=sentence))

    raw = canonical_input_bytes(rows)
    cases = run.load_cases(raw, mwe, core, expected_hash=run.digest(raw), count=240)

    tokenizer = RunnerTokenizer({MARKER[kind]: kind for kind in MALFORMED_KINDS})
    runtime, _, _ = doubles.synthetic_alignment(
        core, make_session=ProductionShapedSession, tokenizer=tokenizer
    )
    runtime.hidden_size = A.HIDDEN_SIZE
    probe_rows = [doubles.probe_record(row, translation="Bees love lemons") for row in rows]

    def fake_probe(argv, *, input, stdout, stderr, cwd, check):
        stdout.write(b"".join(run.json_bytes(row) + b"\n" for row in probe_rows))
        stderr.write(b"synthetic probe log\n")
        return subprocess.CompletedProcess(argv, 0)

    output = run.reserve_output(root / "runner-run", root)
    summary = run.run_batch(
        cases,
        adapter,
        mwe,
        _inventory(mwe, root),
        runtime,
        output,
        invoke=fake_probe,
    )
    run.seal_output(output)
    produced = read_rows(output / "records.jsonl")
    return {
        "run_dir": output,
        "summary": summary,
        "rows": produced,
        "identity": A.input_aggregate_sha256(produced),
        "kinds": kinds,
    }


class RunnerProducedErrorEvidenceTestCase(unittest.TestCase):
    """Runner-persisted malformed diagnostics must replay as preserved ERROR."""

    @classmethod
    def setUpClass(cls) -> None:
        cls._temp = tempfile.TemporaryDirectory()
        cls.root = Path(cls._temp.name).resolve()
        cls.baseline = build_runner_baseline(cls.root)
        cls.private = cls.root / "artifacts" / "RECOVERY-INDEPENDENT-DEV-01"
        cls.private.mkdir(parents=True, mode=0o700)
        cls._patches = [
            patch.object(R, "INPUT_SHA256", cls.baseline["identity"]),
            patch.object(R, "PRIVATE", cls.private),
        ]
        for item in cls._patches:
            item.start()
        cls.recovery_calls: list[list[dict]] = []
        original = R.A.recover_unowned_targets

        def counted(sim, source_tokens, target_tokens, *args, **kwargs):
            cls.recovery_calls.append(list(source_tokens))
            return original(sim, source_tokens, target_tokens, *args, **kwargs)

        with patch.object(R.A, "recover_unowned_targets", side_effect=counted):
            cls.manifest = R.replay(
                cls.baseline["run_dir"] / "records.jsonl",
                cls.baseline["run_dir"] / "tensors",
                cls.private / "replay",
            )
        cls.paired = {
            row["case_id"]: row
            for row in read_rows(cls.private / "replay" / "paired-records.jsonl")
        }

    @classmethod
    def tearDownClass(cls) -> None:
        for item in cls._patches:
            item.stop()
        cls._temp.cleanup()

    def test_runner_actually_persisted_malformed_diagnostics(self) -> None:
        errors = {
            row["case_id"]: row
            for row in self.baseline["rows"]
            if row["extraction"]["status"] == "ERROR"
        }
        self.assertEqual(len(errors), len(MALFORMED_KINDS))
        by_kind: dict[str, dict] = {}
        for index, kind in self.baseline["kinds"].items():
            row = errors[f"SD03-{index:04d}"]
            self.assertEqual(row["extraction"]["reason"], ERROR_REASON)
            tensors = row["alignment"].get("tensors")
            if kind == "overlength":
                self.assertIsNone(tensors, "overlength must persist no tensors")
                continue
            self.assertIsNotNone(tensors, f"{kind} must persist diagnostics")
            by_kind[kind] = tensors["arrays"]

        # The runner copies feed arrays before capture_feed validates them, so
        # these persisted diagnostics genuinely violate the successful contract.
        shape_ids = by_kind["shape"]["feed_input_ids"]
        self.assertEqual(shape_ids["shape"][0], 1)
        self.assertNotEqual(
            shape_ids["shape"], by_kind["shape"]["feed_attention_mask"]["shape"]
        )
        self.assertEqual(by_kind["dtype"]["feed_token_type_ids"]["dtype"], "<f4")
        self.assertNotEqual(
            by_kind["count"]["feed_attention_mask"]["sha256"],
            by_kind["count"]["feed_input_ids"]["sha256"],
        )

    def test_all_240_inputs_are_accounted_for(self) -> None:
        self.assertEqual(self.manifest["rows"], 240)
        self.assertEqual(self.manifest["counts"]["rows"], 240)
        self.assertEqual(
            list(self.paired),
            [f"SD03-{index:04d}" for index in range(1, 241)],
        )
        self.assertEqual(
            self.manifest["counts"]["success_rows"]
            + self.manifest["counts"]["upstream_failures"],
            240,
        )
        self.assertEqual(
            self.manifest["counts"]["upstream_failures"], len(MALFORMED_KINDS)
        )

    def test_malformed_error_rows_are_preserved_in_both_configurations(self) -> None:
        for index, kind in self.baseline["kinds"].items():
            row = self.paired[f"SD03-{index:04d}"]
            with self.subTest(kind=kind):
                self.assertTrue(row["upstream_failure"])
                self.assertEqual(row["baseline_status"], "ERROR")
                self.assertEqual(row["candidate_status"], "ERROR")
                self.assertEqual(row["baseline_reason"], ERROR_REASON)
                self.assertEqual(row["candidate_reason"], ERROR_REASON)
                self.assertEqual(row["baseline_extraction"]["reason"], ERROR_REASON)
                self.assertEqual(row["candidate_extraction"]["reason"], ERROR_REASON)
                self.assertEqual(row["added_edges"], [])
                self.assertEqual(row["recovery_audit"], [])
                self.assertFalse(row["changed_status"])
                self.assertFalse(row["changed_primary"])

    def test_recovery_is_never_dispatched_for_a_failed_row(self) -> None:
        self.assertEqual(len(self.recovery_calls), self.manifest["counts"]["success_rows"])
        markers = set(MARKER.values())
        for tokens in self.recovery_calls:
            self.assertFalse(
                {token["surface"] for token in tokens} & markers,
                "Recovery was dispatched for a runner ERROR row",
            )
        # The seven malformed-feed cases are ERROR in the runner's own output, so
        # they cannot appear among the rows Recovery was dispatched for.
        failed = {f"SD03-{index:04d}" for index in self.baseline["kinds"]}
        succeeded = {
            row["case_id"]
            for row in self.baseline["rows"]
            if row["extraction"]["status"] != "ERROR"
        }
        self.assertEqual(succeeded & failed, set())
        self.assertEqual(len(succeeded), len(self.recovery_calls))

    def test_partial_diagnostics_are_reported_as_saved(self) -> None:
        for index, kind in self.baseline["kinds"].items():
            row = self.paired[f"SD03-{index:04d}"]
            diagnostics = row["partial_tensor_evidence"]
            with self.subTest(kind=kind):
                if kind == "overlength":
                    self.assertIsNone(diagnostics)
                    continue
                self.assertIsNotNone(diagnostics)
                self.assertEqual(diagnostics["path"], f"tensors/{index:03d}.npz")
                self.assertEqual(
                    set(diagnostics["arrays"]),
                    set(self.baseline["rows"][index - 1]["alignment"]["tensors"]["arrays"]),
                )
                for metadata in diagnostics["arrays"].values():
                    self.assertIsInstance(metadata["shape"], list)
                    self.assertIsInstance(metadata["dtype"], str)
                    self.assertEqual(len(metadata["sha256"]), 64)
        shape_index = next(
            index for index, kind in self.baseline["kinds"].items() if kind == "shape"
        )
        arrays = self.paired[f"SD03-{shape_index:04d}"]["partial_tensor_evidence"]["arrays"]
        self.assertEqual(arrays["feed_input_ids"]["shape"][0], 1)
        self.assertEqual(arrays["feed_attention_mask"]["shape"][0], 2)
        self.assertEqual(arrays["feed_input_ids"]["dtype"], "<i8")

    def test_complete_runner_baseline_passes_phase_one(self) -> None:
        self.assertEqual(self.manifest["baseline"]["validated_rows"], 240)
        self.assertTrue(self.manifest["baseline"]["complete"])
        self.assertEqual(
            self.manifest["baseline"]["upstream_failure_reasons"],
            {ERROR_REASON: len(MALFORMED_KINDS)},
        )

    def test_corrupted_diagnostic_identity_blocks_before_recovery(self) -> None:
        shape_index = next(
            index for index, kind in self.baseline["kinds"].items() if kind == "shape"
        )
        run_dir = self.root / "corrupt-run"
        shutil.copytree(self.baseline["run_dir"], run_dir)
        target = run_dir / "tensors" / f"{shape_index:03d}.npz"
        data = bytearray(target.read_bytes())
        data[0] ^= 0xFF
        target.write_bytes(bytes(data))
        self._assert_blocked_before_recovery(
            run_dir, "corrupt-replay", "sealed payload hash mismatch"
        )

    def test_resaved_diagnostic_with_stale_metadata_blocks_before_recovery(self) -> None:
        shape_index = next(
            index for index, kind in self.baseline["kinds"].items() if kind == "shape"
        )
        run_dir = self.root / "stale-run"
        shutil.copytree(self.baseline["run_dir"], run_dir)
        records_path = run_dir / "records.jsonl"
        rows = read_rows(records_path)
        row = rows[shape_index - 1]
        path = run_dir / "tensors" / f"{shape_index:03d}.npz"
        with np.load(path, allow_pickle=False) as loaded:
            arrays = {name: loaded[name] for name in loaded.files}
        # Change only the on-disk shape, keep recorded metadata, and repair the
        # file hash so only the recorded array identity can catch the change.
        arrays["feed_input_ids"] = np.zeros((3, 5), dtype=np.int64)
        with path.open("wb") as stream:
            np.savez(stream, **arrays)
        row["alignment"]["tensors"]["sha256"] = R.sha256_file(path)
        records_path.write_bytes(
            b"".join(A.canonical_json(item) + b"\n" for item in rows)
        )
        self._resign(run_dir)
        self._assert_blocked_before_recovery(
            run_dir, "stale-replay", r"shape .* != "
        )

    def test_unreadable_diagnostic_archive_blocks_before_recovery(self) -> None:
        shape_index = next(
            index for index, kind in self.baseline["kinds"].items() if kind == "shape"
        )
        run_dir = self.root / "unreadable-run"
        shutil.copytree(self.baseline["run_dir"], run_dir)
        records_path = run_dir / "records.jsonl"
        rows = read_rows(records_path)
        path = run_dir / "tensors" / f"{shape_index:03d}.npz"
        path.write_bytes(b"not a numpy archive at all")
        rows[shape_index - 1]["alignment"]["tensors"]["sha256"] = R.sha256_file(path)
        records_path.write_bytes(
            b"".join(A.canonical_json(item) + b"\n" for item in rows)
        )
        self._resign(run_dir)
        self._assert_blocked_before_recovery(
            run_dir, "unreadable-replay", "tensor archive cannot be read"
        )

    def test_unexpected_diagnostic_array_names_are_accepted_for_error_rows(self) -> None:
        shape_index = next(
            index for index, kind in self.baseline["kinds"].items() if kind == "shape"
        )
        run_dir = self.root / "renamed-run"
        shutil.copytree(self.baseline["run_dir"], run_dir)
        records_path = run_dir / "records.jsonl"
        rows = read_rows(records_path)
        row = rows[shape_index - 1]
        path = run_dir / "tensors" / f"{shape_index:03d}.npz"
        with np.load(path, allow_pickle=False) as loaded:
            arrays = {name: loaded[name] for name in loaded.files}
        # The runner persists fixed-before-validation names, so an upstream
        # session whose input set diverges can legitimately leave a feed array
        # outside the normal successful-row inventory.
        arrays["feed_unexpected_ids"] = arrays["feed_input_ids"].copy()
        with path.open("wb") as stream:
            np.savez(stream, **arrays)
        row["alignment"]["tensors"]["arrays"] = {
            name: {
                "shape": list(array.shape),
                "dtype": array.dtype.str,
                "sha256": hashlib.sha256(array.tobytes()).hexdigest(),
            }
            for name, array in arrays.items()
        }
        row["alignment"]["tensors"]["sha256"] = R.sha256_file(path)
        records_path.write_bytes(
            b"".join(A.canonical_json(item) + b"\n" for item in rows)
        )
        self._resign(run_dir)
        output = self.private / "renamed-replay"
        calls: list[list[dict]] = []
        original = R.A.recover_unowned_targets

        def counted(sim, source_tokens, target_tokens, *args, **kwargs):
            calls.append(list(source_tokens))
            return original(sim, source_tokens, target_tokens, *args, **kwargs)

        with patch.object(R.A, "recover_unowned_targets", side_effect=counted):
            manifest = R.replay(
                run_dir / "records.jsonl", run_dir / "tensors", output
            )
        self.assertEqual(manifest["counts"]["upstream_failures"], len(MALFORMED_KINDS))
        pairs = {
            item["case_id"]: item for item in read_rows(output / "paired-records.jsonl")
        }
        diagnostics = pairs[f"SD03-{shape_index:04d}"]["partial_tensor_evidence"]
        self.assertIn("feed_unexpected_ids", diagnostics["arrays"])
        markers = set(MARKER.values())
        for tokens in calls:
            self.assertFalse(
                {token["surface"] for token in tokens} & markers,
                "Recovery ran for the malformed ERROR row",
            )
        self.assertEqual(len(calls), manifest["counts"]["success_rows"])

    def test_successful_row_strict_array_contract_is_retained(self) -> None:
        success_index = next(
            index
            for index in range(1, 241)
            if index not in self.baseline["kinds"]
        )
        for mutation, message in (
            ("drop", r"tensor array names differ"),
            ("extra", r"tensor array names differ"),
        ):
            with self.subTest(mutation=mutation):
                run_dir = self.root / f"strict-{mutation}"
                shutil.copytree(self.baseline["run_dir"], run_dir)
                records_path = run_dir / "records.jsonl"
                rows = read_rows(records_path)
                row = rows[success_index - 1]
                path = run_dir / "tensors" / f"{success_index:03d}.npz"
                with np.load(path, allow_pickle=False) as loaded:
                    arrays = {name: loaded[name] for name in loaded.files}
                if mutation == "drop":
                    removed = arrays.pop("target_pre_slice")
                    del row["alignment"]["tensors"]["arrays"]["target_pre_slice"]
                else:
                    arrays["source_post_copy"] = arrays["source_post_slice"].copy()
                    row["alignment"]["tensors"]["arrays"]["source_post_copy"] = {
                        "shape": list(arrays["source_post_copy"].shape),
                        "dtype": arrays["source_post_copy"].dtype.str,
                        "sha256": hashlib.sha256(
                            arrays["source_post_copy"].tobytes()
                        ).hexdigest(),
                    }
                with path.open("wb") as stream:
                    np.savez(stream, **arrays)
                row["alignment"]["tensors"]["sha256"] = R.sha256_file(path)
                records_path.write_bytes(
                    b"".join(A.canonical_json(item) + b"\n" for item in rows)
                )
                self._resign(run_dir)
                calls: list[tuple] = []

                def counted(*args, **kwargs):
                    calls.append(args)
                    raise AssertionError("Recovery ran for a malformed success row")

                with patch.object(R.A, "recover_unowned_targets", side_effect=counted):
                    with self.assertRaisesRegex(R.ReplayError, message):
                        R.replay(
                            run_dir / "records.jsonl",
                            run_dir / "tensors",
                            self.private / f"strict-{mutation}-replay",
                        )
                self.assertEqual(calls, [])

    def _resign(self, run_dir: Path) -> None:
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

    def _assert_blocked_before_recovery(
        self, run_dir: Path, output_name: str, message: str
    ) -> None:
        calls: list[tuple] = []

        def counted(*args, **kwargs):
            calls.append(args)
            raise AssertionError("Recovery ran despite invalid diagnostics")

        with patch.object(R.A, "recover_unowned_targets", side_effect=counted):
            with self.assertRaisesRegex(R.ReplayError, message):
                R.replay(
                    run_dir / "records.jsonl",
                    run_dir / "tensors",
                    self.private / output_name,
                )
        self.assertEqual(calls, [])
        self.assertFalse((self.private / output_name).exists())


if __name__ == "__main__":
    unittest.main(verbosity=2)
