#!/usr/bin/env python3
"""ANCHORED-INDEPENDENT-DEV-01 Stage C: SEMDEV-03 identity adaptation tests.

Covers the frozen profile itself, cross-module agreement, and every rejection
the technical lead required: the old SD02 namespace, wrong hash, wrong count,
duplicate / reordered / missing / out-of-range case IDs, an incompatible runtime
manifest, the previous execution authorization label, and the private output
restriction. No model, ONNX session, corpus or gold is involved.
"""

from __future__ import annotations

import importlib.util
import json
import sys
import tempfile
import unittest
import uuid
from pathlib import Path
from unittest.mock import patch

HERE = Path(__file__).resolve().parent
ACCEPTED = HERE.parent / "recovery-independent-dev-01"
if str(ACCEPTED) not in sys.path:
    sys.path.insert(0, str(ACCEPTED))

import anchored_span as S  # noqa: E402
import replay_candidate as R  # noqa: E402
import run_semdev as run  # noqa: E402

A = S.A
core = S.core
IDENTITY = R.IDENTITY

PROFILE_PATH = HERE.parent / "semdev03_identity.py"


def load_profile():
    """Load the profile exactly as the three pipeline modules do."""
    spec = importlib.util.spec_from_file_location("profile_under_test", PROFILE_PATH)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def ordered_rows(identity, count=None, *, start=1, transform=None):
    """Synthetic input rows in the frozen SD03 order."""
    count = identity.EXPECTED_CASES if count is None else count
    rows = [
        {
            "case_id": f"{identity.CASE_ID_PREFIX}{index:04d}",
            "sentence": f"🐝 limones {index}",
            "tap": {"surface": "limones", "start_utf16": 3, "end_utf16": 10},
        }
        for index in range(start, start + count)
    ]
    if transform is not None:
        rows = transform(rows)
    return rows


def verified_module(name: str, role: str):
    """Reuse an already verified pin, or load it exactly as the runner does.

    A combined discovery run may have loaded the same pin in another module's
    class setup; treating that verified module as an unverified preload would
    be a false failure, so the origin is re-checked instead.
    """
    existing = sys.modules.get(name)
    if existing is not None:
        expected = str(run.PINS[role].path)
        if getattr(existing, "__file__", None) != expected:
            raise AssertionError(f"{name}: unexpected preloaded origin")
        return existing
    return run.load_pinned(name, role)


class ProfileTestCase(unittest.TestCase):
    """The static profile is the single source of dataset identity."""

    def test_profile_has_the_authorized_values(self) -> None:
        profile = load_profile()
        self.assertEqual(profile.DATASET_ID, "SEMDEV-03")
        self.assertEqual(profile.CASE_ID_PREFIX, "SD03-")
        self.assertEqual(profile.EXPECTED_CASES, 240)
        self.assertEqual(
            profile.INPUT_SHA256,
            "00c310854befcc98915b7fb85b30d8929ac227c3fe7f930e0f23ffd9b5b8b1bc",
        )
        self.assertEqual(
            profile.PRIVATE_ROOT, "artifacts/ANCHORED-INDEPENDENT-DEV-01"
        )
        self.assertEqual(profile.AUTHORIZATION, "semdev03-authorized")
        self.assertEqual(
            profile.RUNTIME_SCHEMA, "anchored-independent-dev-runtime-v1"
        )
        self.assertEqual(profile.PAIRED_SCHEMA, "anchored-independent-dev-paired-v1")

    def test_profile_is_one_module_at_one_location(self) -> None:
        self.assertTrue(PROFILE_PATH.is_file())
        found = sorted(
            p.name for p in HERE.parent.glob("*identity*.py")
        )
        self.assertEqual(found, ["semdev03_identity.py"])

    def test_ordered_namespace_is_complete_and_exact(self) -> None:
        profile = load_profile()
        self.assertEqual(len(profile.CASE_IDS), 240)
        self.assertEqual(profile.CASE_IDS[0], "SD03-0001")
        self.assertEqual(profile.CASE_IDS[-1], "SD03-0240")
        self.assertEqual(len(set(profile.CASE_IDS)), 240)
        profile.check_ordered_case_ids(list(profile.CASE_IDS))

    def test_identical_profile_identity_across_all_three_modules(self) -> None:
        runner = run.IDENTITY
        replay = R.IDENTITY
        anchored = S.IDENTITY
        for module in (runner, replay, anchored):
            self.assertIs(module, IDENTITY)
            self.assertEqual(module.DATASET_ID, "SEMDEV-03")
            self.assertEqual(module.EXPECTED_CASES, 240)
            self.assertEqual(module.CASE_ID_PREFIX, "SD03-")
            self.assertEqual(
                module.INPUT_SHA256,
                "00c310854befcc98915b7fb85b30d8929ac227c3fe7f930e0f23ffd9b5b8b1bc",
            )
            self.assertEqual(module.__file__, str(PROFILE_PATH))

    def test_module_constants_derive_from_the_profile(self) -> None:
        self.assertEqual(run.COUNT, IDENTITY.EXPECTED_CASES)
        self.assertEqual(run.INPUT_SHA256, IDENTITY.INPUT_SHA256)
        self.assertEqual(run.CASE_ID_PREFIX, IDENTITY.CASE_ID_PREFIX)
        self.assertEqual(run.PRIVATE, IDENTITY.PRIVATE)
        self.assertEqual(run.AUTHORIZATION, IDENTITY.AUTHORIZATION)
        self.assertEqual(run.SCHEMA, IDENTITY.RUNTIME_SCHEMA)
        self.assertEqual(R.EXPECTED_CASES, IDENTITY.EXPECTED_CASES)
        self.assertEqual(R.INPUT_SHA256, IDENTITY.INPUT_SHA256)
        self.assertEqual(R.CASE_ID_PREFIX, IDENTITY.CASE_ID_PREFIX)
        self.assertEqual(R.PRIVATE, IDENTITY.PRIVATE)
        self.assertEqual(R.SCHEMA, IDENTITY.PAIRED_SCHEMA)
        self.assertEqual(S.EXPECTED_CASES, IDENTITY.EXPECTED_CASES)
        self.assertEqual(S.INPUT_SHA256, IDENTITY.INPUT_SHA256)
        self.assertEqual(S.CASE_ID_PREFIX, IDENTITY.CASE_ID_PREFIX)
        self.assertEqual(S.PRIVATE, IDENTITY.PRIVATE)
        self.assertEqual(S.SCHEMA, IDENTITY.PAIRED_SCHEMA)

    def test_runtime_manifest_carries_the_sd03_identity(self) -> None:
        manifest = run.manifest_identity()
        self.assertEqual(manifest["schema_version"], IDENTITY.RUNTIME_SCHEMA)
        self.assertEqual(manifest["input"]["sha256"], IDENTITY.INPUT_SHA256)
        self.assertEqual(manifest["input"]["records"], IDENTITY.EXPECTED_CASES)

    def test_private_roots_are_the_authorized_directory(self) -> None:
        expected = HERE.parents[3] / "artifacts/ANCHORED-INDEPENDENT-DEV-01"
        for private in (run.PRIVATE, R.PRIVATE, S.PRIVATE):
            self.assertEqual(private, expected)
        # The directory is created by the authorized preparation step; assert the
        # resolved path, and create it if this is a fresh worktree.
        expected.mkdir(parents=True, mode=0o700, exist_ok=True)
        for private in (run.PRIVATE, R.PRIVATE, S.PRIVATE):
            self.assertTrue(private.is_dir())

    def test_algorithms_and_dependencies_are_not_reimplemented(self) -> None:
        """The identity module imports no pipeline module and pins nothing."""
        source = PROFILE_PATH.read_text(encoding="utf-8")
        for forbidden in (
            "recovery-independent-dev-01",
            "anchored-target-span-01",
            "adapter",
            "simalign",
            "onnx",
            "torch",
        ):
            self.assertNotIn(forbidden, source)


class NamespaceRejectionTestCase(unittest.TestCase):
    """The runner rejects every non-frozen sequence before inference."""

    @classmethod
    def setUpClass(cls) -> None:
        cls.mwe = verified_module("mwe_core", "mwe_core")
        cls.core = verified_module("simalign_core", "simalign_core")

    def load(self, rows, count=None):
        raw = b"".join(run.json_bytes(row) + b"\n" for row in rows)
        return run.load_cases(
            raw,
            self.mwe,
            self.core,
            expected_hash=run.digest(raw),
            count=len(rows) if count is None else count,
        )

    def test_valid_synthetic_sd03_input_is_accepted(self) -> None:
        rows = ordered_rows(IDENTITY)
        cases = self.load(rows)
        self.assertEqual(len(cases), 240)
        self.assertEqual([c["case_id"] for c in cases], list(IDENTITY.CASE_IDS))

    def test_old_sd02_namespace_is_rejected(self) -> None:
        rows = ordered_rows(
            IDENTITY, transform=lambda rs: [
                {**r, "case_id": r["case_id"].replace("SD03-", "SD02-")} for r in rs
            ]
        )
        with self.assertRaisesRegex(run.RunError, "SEMDEV-03 namespace"):
            self.load(rows)

    def test_single_old_namespace_id_inside_a_valid_sequence_is_rejected(self) -> None:
        rows = ordered_rows(IDENTITY)

        def corrupt(items):
            items[17] = {**items[17], "case_id": "SD02-0018"}
            return items

        with self.assertRaisesRegex(run.RunError, "SEMDEV-03 namespace"):
            self.load(ordered_rows(IDENTITY, transform=corrupt))

    def test_wrong_input_hash_is_rejected(self) -> None:
        rows = ordered_rows(IDENTITY)
        raw = b"".join(run.json_bytes(row) + b"\n" for row in rows)
        with self.assertRaisesRegex(run.RunError, "SHA-256"):
            run.load_cases(raw, self.mwe, self.core, expected_hash="0" * 64)

    def test_wrong_count_is_rejected(self) -> None:
        rows = ordered_rows(IDENTITY, count=239)
        # A 239-row sequence claiming the frozen 240 count must fail on size.
        with self.assertRaisesRegex(run.RunError, "expected exactly 240"):
            self.load(rows, count=run.COUNT)

    def test_duplicate_case_ids_are_rejected(self) -> None:
        def duplicate(items):
            items[5] = {**items[5], "case_id": items[4]["case_id"]}
            return items

        with self.assertRaisesRegex(run.RunError, "duplicate input ID or sentence"):
            self.load(ordered_rows(IDENTITY, transform=duplicate))

    def test_reordered_case_ids_are_rejected(self) -> None:
        def swap(items):
            items[3], items[4] = items[4], items[3]
            return items

        with self.assertRaisesRegex(run.RunError, "not in the frozen order"):
            self.load(ordered_rows(IDENTITY, transform=swap))

    def test_missing_case_id_is_rejected(self) -> None:
        # Drop an interior case: the sequence stays 239 rows but claims 240.
        rows = ordered_rows(IDENTITY)
        del rows[100]
        with self.assertRaisesRegex(run.RunError, "expected exactly 240"):
            self.load(rows, count=run.COUNT)

    def test_out_of_range_case_id_is_rejected(self) -> None:
        def out_of_range(items):
            items[-1] = {**items[-1], "case_id": "SD03-0241"}
            return items

        with self.assertRaisesRegex(run.RunError, "outside the frozen namespace"):
            self.load(ordered_rows(IDENTITY, transform=out_of_range))

    def test_zero_padded_below_range_is_rejected(self) -> None:
        def below(items):
            items[0] = {**items[0], "case_id": "SD03-0000"}
            return items

        with self.assertRaisesRegex(run.RunError, "outside the frozen namespace"):
            self.load(ordered_rows(IDENTITY, transform=below))

    def test_unpadded_and_wrong_width_ids_are_rejected(self) -> None:
        for bad in ("SD03-1", "SD03-00001", "SD03-000a", "sd03-0001", "SD03_0001"):
            with self.subTest(case_id=bad):
                with self.assertRaises(run.RunError):
                    self.load(
                        ordered_rows(
                            IDENTITY,
                            transform=lambda rs, bad=bad: [
                                {**rs[0], "case_id": bad}, *rs[1:]
                            ],
                        )
                    )

    def test_order_gate_runs_before_any_runtime_is_loaded(self) -> None:
        """Reordering must fail without touching a model, session or tokenizer."""
        def swap(items):
            items[1], items[2] = items[2], items[1]
            return items

        rows = ordered_rows(IDENTITY, transform=swap)
        raw = b"".join(run.json_bytes(row) + b"\n" for row in rows)
        with patch.object(
            run, "load_pinned", side_effect=AssertionError("runtime loaded too early")
        ), patch.object(
            run, "check_environment", side_effect=AssertionError("runtime loaded too early")
        ):
            with self.assertRaisesRegex(run.RunError, "not in the frozen order"):
                run.load_cases(
                    raw,
                    self.mwe,
                    self.core,
                    expected_hash=run.digest(raw),
                    count=run.COUNT,
                )


class ManifestAndAuthorizationTestCase(unittest.TestCase):
    """Manifest identity and the authorized execution label are frozen."""

    def test_current_manifest_validates(self) -> None:
        raw = (json.dumps(run.manifest_identity(), indent=2) + "\n").encode("utf-8")
        self.assertEqual(run.validate_manifest(raw)["schema_version"], IDENTITY.RUNTIME_SCHEMA)

    def test_incompatible_runtime_schema_is_rejected(self) -> None:
        manifest = run.manifest_identity()
        manifest["schema_version"] = "recovery-independent-dev-runtime-v1"
        raw = (json.dumps(manifest, indent=2) + "\n").encode("utf-8")
        with self.assertRaisesRegex(run.RunError, "runtime manifest"):
            run.validate_manifest(raw)

    def test_incompatible_input_identity_is_rejected(self) -> None:
        for field, value in (
            ("sha256", "67ef077b8ba3c2ad0b6ff797a24e0391cc01935d7e86a65a25d4337896b60fca"),
            ("records", 240 + 1),
        ):
            with self.subTest(field=field):
                manifest = run.manifest_identity()
                manifest["input"] = {**manifest["input"], field: value}
                raw = (json.dumps(manifest, indent=2) + "\n").encode("utf-8")
                with self.assertRaisesRegex(run.RunError, "runtime manifest"):
                    run.validate_manifest(raw)

    def test_previous_authorization_label_is_rejected(self) -> None:
        self.assertEqual(run.AUTHORIZATION, "semdev03-authorized")
        with tempfile.TemporaryDirectory() as name:
            output = Path(name).resolve() / "out"
            with self.assertRaises(SystemExit), patch("sys.stderr"):
                run.main(
                    [
                        "--input", str(Path(name) / "missing.jsonl"),
                        "--manifest", str(Path(name) / "missing.json"),
                        "--output", str(output),
                        "--execution-mode", "stage-d-authorized",
                    ]
                )

    def test_previous_private_root_is_not_used(self) -> None:
        for private in (run.PRIVATE, R.PRIVATE, S.PRIVATE):
            self.assertNotIn("RECOVERY-INDEPENDENT-DEV-01", str(private))
            self.assertNotIn("ANCHORED-TARGET-SPAN-01", str(private))
            self.assertIn("ANCHORED-INDEPENDENT-DEV-01", str(private))


class PrivateOutputRestrictionTestCase(unittest.TestCase):
    """Every module keeps the direct-child private output restriction."""

    def test_runner_rejects_output_outside_the_private_root(self) -> None:
        with tempfile.TemporaryDirectory() as name:
            root = Path(name).resolve()
            private = root / "private"
            private.mkdir()
            outside = root / "outside"
            with self.assertRaisesRegex(run.RunError, "direct child"):
                run.reserve_output(outside, private)
            nested = private / "nested" / "out"
            with self.assertRaisesRegex(run.RunError, "direct child"):
                run.reserve_output(nested, private)
            existing = private / "existing"
            existing.mkdir()
            with self.assertRaises(FileExistsError):
                run.reserve_output(existing, private)
            allowed = private / "fresh"
            self.assertEqual(run.reserve_output(allowed, private), allowed)

    def test_replay_rejects_output_outside_the_private_root(self) -> None:
        with tempfile.TemporaryDirectory() as name:
            root = Path(name).resolve()
            private = root / "private"
            private.mkdir()
            with self.assertRaisesRegex(R.ReplayError, "direct child"):
                R.require_output_free(root / "outside", private)
            with self.assertRaisesRegex(R.ReplayError, "direct child"):
                R.require_output_free(private / "nested" / "out", private)

    def test_anchored_rejects_output_outside_the_private_root(self) -> None:
        with tempfile.TemporaryDirectory() as name:
            root = Path(name).resolve()
            private = root / "private"
            private.mkdir()
            with self.assertRaisesRegex(S.AnchoredError, "direct child"):
                S.require_output_free(root / "outside", private)
            with self.assertRaisesRegex(S.AnchoredError, "direct child"):
                S.require_output_free(private / "nested" / "out", private)


class IdentityOriginTestCase(unittest.TestCase):
    """A substituted profile cannot be injected into the pipeline."""

    def test_profile_module_name_is_fixed(self) -> None:
        self.assertEqual(run.IDENTITY_MODULE_NAME, "anchored_independent_dev_identity")
        self.assertEqual(R.IDENTITY_MODULE_NAME, "anchored_independent_dev_identity")
        self.assertEqual(S.IDENTITY_MODULE_NAME, "anchored_independent_dev_identity")

    def test_legitimate_profile_is_shared_not_reloaded(self) -> None:
        # One shared object for every legitimate pipeline import, and every
        # loader returns that same object rather than reloading it.
        self.assertIs(run.IDENTITY, R.IDENTITY)
        self.assertIs(R.IDENTITY, S.IDENTITY)
        sys.modules.get(run.IDENTITY_MODULE_NAME)
        self.assertIs(sys.modules[run.IDENTITY_MODULE_NAME], run.IDENTITY)
        for loader in (run._load_identity, R._load_identity, S._load_identity):
            self.assertIs(loader(), run.IDENTITY)

    def test_every_loader_rejects_a_foreign_module_in_sys_modules(self) -> None:
        """The real defect: a preloaded module was returned without origin checks."""
        name = run.IDENTITY_MODULE_NAME
        saved = sys.modules[name]
        try:
            with tempfile.TemporaryDirectory() as directory:
                foreign_path = Path(directory).resolve() / "foreign_profile.py"
                foreign_path.write_text(
                    "DATASET_ID = 'FOREIGN'\n"
                    "CASE_ID_PREFIX = 'XX-'\n"
                    "EXPECTED_CASES = 1\n"
                    "INPUT_SHA256 = '" + "0" * 64 + "'\n",
                    encoding="utf-8",
                )
                spec = importlib.util.spec_from_file_location(name, foreign_path)
                foreign = importlib.util.module_from_spec(spec)
                spec.loader.exec_module(foreign)
                self.assertEqual(foreign.DATASET_ID, "FOREIGN")
                sys.modules[name] = foreign

                for label, loader, error in (
                    ("run_semdev", run._load_identity, ImportError),
                    ("replay_candidate", R._load_identity, ImportError),
                    ("anchored_span", S._load_identity, S.AnchoredError),
                ):
                    with self.subTest(loader=label):
                        with self.assertRaises(error) as caught:
                            loader()
                        message = str(caught.exception)
                        self.assertIn(name, message)
                        self.assertIn("foreign_profile.py", message)
                        self.assertIn("semdev03_identity.py", message)
                # The foreign module must still be the one registered: rejection
                # is a refusal to accept it, not a silent replacement.
                self.assertIs(sys.modules[name], foreign)
        finally:
            sys.modules[name] = saved
        # State is restored: the legitimate profile is usable again.
        self.assertIs(sys.modules[name], saved)
        for loader in (run._load_identity, R._load_identity, S._load_identity):
            self.assertIs(loader(), saved)

    def test_a_foreign_module_cannot_vouch_for_itself(self) -> None:
        """A foreign module with a self-validating method is still rejected.

        The loaders must derive the origin independently. If they delegated to
        ``module.verify_location(module)``, this foreign module — which returns
        success from that method — would be accepted.
        """
        name = run.IDENTITY_MODULE_NAME
        saved = sys.modules[name]
        try:
            with tempfile.TemporaryDirectory() as directory:
                foreign_path = Path(directory).resolve() / "self_vouching.py"
                foreign_path.write_text(
                    "DATASET_ID = 'FOREIGN'\n"
                    "def verify_location(module):\n"
                    "    return None\n",
                    encoding="utf-8",
                )
                spec = importlib.util.spec_from_file_location(name, foreign_path)
                foreign = importlib.util.module_from_spec(spec)
                spec.loader.exec_module(foreign)
                self.assertIsNone(foreign.verify_location(foreign))
                sys.modules[name] = foreign

                for label, loader, error in (
                    ("run_semdev", run._load_identity, ImportError),
                    ("replay_candidate", R._load_identity, ImportError),
                    ("anchored_span", S._load_identity, S.AnchoredError),
                ):
                    with self.subTest(loader=label):
                        with self.assertRaises(error):
                            loader()
        finally:
            sys.modules[name] = saved
        self.assertIs(sys.modules[name], saved)

    def test_both_loaders_derive_the_same_canonical_origin(self) -> None:
        expected = (HERE.parent / "semdev03_identity.py").resolve()
        for loader in (run._identity_origin, R._identity_origin, S._identity_origin):
            self.assertEqual(loader(), expected)
            self.assertEqual(loader(run.IDENTITY_PATH), expected)
        self.assertEqual(Path(run.IDENTITY.__file__).resolve(), expected)


class MainOrderingTestCase(unittest.TestCase):
    """The real main() must reject bad case-ID order before any model work.

    Verified source-module loading and runtime preflight are allowed to precede
    ``load_cases``; the assertion is that nothing after it — inventory load,
    tokenizer load, ONNX session creation, probe execution or inference — runs.
    """

    @classmethod
    def setUpClass(cls) -> None:
        cls.mwe = verified_module("mwe_core", "mwe_core")
        cls.core = verified_module("simalign_core", "simalign_core")
        cls.adapter = verified_module("run_bergamot", "bergamot_adapter")

    def setUp(self) -> None:
        self._temp = tempfile.TemporaryDirectory()
        self.addCleanup(self._temp.cleanup)
        self.root = Path(self._temp.name).resolve()

    def workload(self, rows):
        """Record every step that must not happen for a rejected order."""
        reached: list[str] = []

        def forbidden(label):
            def call(*args, **kwargs):
                reached.append(label)
                raise AssertionError(f"{label} ran before case-ID validation")
            return call

        def fake_probe(*args, **kwargs):
            reached.append("probe")
            raise AssertionError("probe ran before case-ID validation")

        raw = b"".join(run.json_bytes(row) + b"\n" for row in rows)
        input_path = self.root / "input.jsonl"
        input_path.write_bytes(raw)
        manifest_path = self.root / "runtime-manifest.json"
        manifest_path.write_bytes(
            (json.dumps(run.manifest_identity(), indent=2) + "\n").encode("utf-8")
        )
        output = run.PRIVATE / f"synthetic-order-probe-{uuid.uuid4().hex[:12]}"
        created = not run.PRIVATE.exists()
        run.PRIVATE.mkdir(parents=True, mode=0o700, exist_ok=True)
        if created:
            self.addCleanup(lambda: run.PRIVATE.rmdir())
        self.addCleanup(
            lambda: output.is_dir() and not any(output.iterdir()) and output.rmdir()
        )
        self.assertFalse(output.exists(), "stale probe output")
        # main() calls load_cases with no arguments, so the synthetic hash and
        # count must come from the def-time defaults. This is the same test-only
        # mechanism the accepted runner fixture uses, applied where the CLI reads
        # it; the production defaults on disk are untouched.
        defaults = dict(run.load_cases.__kwdefaults__)
        run.load_cases.__kwdefaults__.update(
            expected_hash=run.digest(raw), count=len(rows)
        )
        self.addCleanup(run.load_cases.__kwdefaults__.update, defaults)
        patches = [
            patch.object(run, "check_environment", lambda: {"double": True}),
            patch.object(run, "load_pinned", self._pinned),
            patch.object(run, "probe_batch", fake_probe),
        ]
        return input_path, manifest_path, output, reached, patches

    def _pinned(self, name, role, *, package=False):
        """Return the accepted verified modules; block loader/runtime ones."""
        if role == "mwe_core":
            return self.mwe
        if role == "simalign_core":
            return self.core
        if role == "bergamot_adapter":
            return self.adapter
        raise AssertionError(f"{role} loaded before case-ID validation")

    def test_main_rejects_disordered_case_ids_before_any_model_work(self) -> None:
        rows = [
            {
                "case_id": f"SD03-{index:04d}",
                "sentence": f"🐝 limones {index}",
                "tap": {"surface": "limones", "start_utf16": 3, "end_utf16": 10},
            }
            for index in range(1, run.COUNT + 1)
        ]
        # Swap two adjacent case IDs: still 240 unique, valid-format IDs.
        rows[10], rows[11] = rows[11], rows[10]
        input_path, manifest_path, output, reached, patches = self.workload(rows)
        for item in patches:
            item.start()
            self.addCleanup(item.stop)
        with patch.object(
            run.importlib, "import_module", side_effect=AssertionError("runtime import")
        ):
            with self.assertRaises(run.RunError) as caught:
                run.main(
                    [
                        "--input", str(input_path),
                        "--manifest", str(manifest_path),
                        "--output", str(output),
                        "--execution-mode", run.AUTHORIZATION,
                    ]
                )
        self.assertIn("not in the frozen order", str(caught.exception))
        self.assertEqual(reached, [], f"work ran before validation: {reached}")
        self.assertFalse(output.exists())

    def test_main_rejects_the_old_namespace_before_any_model_work(self) -> None:
        rows = [
            {
                "case_id": f"SD02-{index:04d}",
                "sentence": f"🐝 limones {index}",
                "tap": {"surface": "limones", "start_utf16": 3, "end_utf16": 10},
            }
            for index in range(1, run.COUNT + 1)
        ]
        input_path, manifest_path, output, reached, patches = self.workload(rows)
        for item in patches:
            item.start()
            self.addCleanup(item.stop)
        with self.assertRaises(run.RunError) as caught:
            run.main(
                [
                    "--input", str(input_path),
                    "--manifest", str(manifest_path),
                    "--output", str(output),
                    "--execution-mode", run.AUTHORIZATION,
                ]
            )
        self.assertIn("SEMDEV-03 namespace", str(caught.exception))
        self.assertEqual(reached, [])
        self.assertFalse(output.exists())


if __name__ == "__main__":
    unittest.main(verbosity=2)
