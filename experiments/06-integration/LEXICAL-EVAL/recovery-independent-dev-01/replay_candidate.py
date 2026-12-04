#!/usr/bin/env python3
"""Candidate replay over saved SEMDEV-03 baseline evidence.

This module never calls Bergamot, ONNX or any model. It consumes the baseline
records produced by run_semdev.py in two strictly separated phases:

Phase 1 validates the complete saved baseline: the sealed payload inventory,
all 240 input identities in the frozen order, every successful-row tensor file
and array identity, the original BPE and word alignment pairs, and every saved
extraction object. No candidate work happens in this phase.
Phase 2 applies the fixed Recovery adapter only after Phase 1 has passed for
the complete baseline, then extracts the candidate spans with the unchanged
extractor.

Failure contract:
- an upstream failure row stays a failure row in both configurations and keeps
  its original failure reason; it may legitimately have no tensor file or only
  partial diagnostic tensors whose recorded identity is still checked;
- a successful row with missing or corrupted evidence blocks replay;
- no candidate work happens before the complete baseline is validated;
- an existing output directory is rejected, never overwritten;
- every output is complete: there is no partial-dataset path.
"""

from __future__ import annotations

import argparse
import hashlib
import importlib.util
import json
import sys
from pathlib import Path, PurePosixPath
from types import ModuleType
from typing import Any, Mapping, Sequence

import numpy as np

HERE = Path(__file__).resolve().parent
# The paired evidence contains sentence and MT text, so it is a private
# artifact. The worktree root keeps that path inside the ignored artifacts tree.
WORKTREE = HERE.parents[3]

# --- Dataset identity (single static profile, no configuration) -------------
IDENTITY_PATH = HERE.parent / "semdev03_identity.py"
IDENTITY_MODULE_NAME = "anchored_independent_dev_identity"


def _identity_origin(path=IDENTITY_PATH):
    """The canonical profile path derived by this module, resolved once."""
    return Path(path).resolve()


def _load_identity(path=IDENTITY_PATH):
    origin = _identity_origin(path)
    existing = sys.modules.get(IDENTITY_MODULE_NAME)
    if existing is not None:
        # Verify the actual origin here, not via the module's own method: a
        # foreign module could otherwise vouch for itself.
        actual = getattr(existing, "__file__", None)
        if actual is None or Path(actual).resolve() != origin:
            raise ImportError(
                f"{IDENTITY_MODULE_NAME}: already loaded from {actual!r}, "
                f"expected {str(origin)!r}"
            )
        return existing
    if not origin.is_file():
        raise ImportError(f"identity profile missing at {origin}")
    spec = importlib.util.spec_from_file_location(IDENTITY_MODULE_NAME, origin)
    if spec is None or spec.loader is None:
        raise ImportError("cannot build identity loader")
    module = importlib.util.module_from_spec(spec)
    sys.modules[IDENTITY_MODULE_NAME] = module
    try:
        spec.loader.exec_module(module)
    except BaseException:
        sys.modules.pop(IDENTITY_MODULE_NAME, None)
        raise
    # Verify the designated origin for the newly loaded module as well.
    actual = getattr(module, "__file__", None)
    if actual is None or Path(actual).resolve() != origin:
        sys.modules.pop(IDENTITY_MODULE_NAME, None)
        raise ImportError(
            f"{IDENTITY_MODULE_NAME}: loaded from {actual!r}, "
            f"expected {str(origin)!r}"
        )
    return module


IDENTITY = _load_identity()
DATASET_ID = IDENTITY.DATASET_ID
EXPECTED_CASES = IDENTITY.EXPECTED_CASES
CASE_ID_PREFIX = IDENTITY.CASE_ID_PREFIX
INPUT_SHA256 = IDENTITY.INPUT_SHA256
SCHEMA = IDENTITY.PAIRED_SCHEMA
PRIVATE = IDENTITY.PRIVATE
EXPERIMENT_ROOT = HERE.parent
# The designated research adapter. Loading by explicit path keeps the CLI free
# of sys.path/PYTHONPATH assumptions and forbids any same-named module from
# another directory from standing in for it.
ADAPTER_PATH = EXPERIMENT_ROOT / "semdev-unowned-target-recovery-01" / "adapter.py"
ADAPTER_MODULE_NAME = "recovery_independent_stage_d_adapter"

EXTRACTION_FIELDS = {
    "linked_target_indices",
    "linked_target_surfaces",
    "trimmed_leading_punctuation_indices",
    "trimmed_trailing_punctuation_indices",
    "retained_target_indices",
    "retained_target_surfaces",
    "status",
    "abstention_reason",
    "target_span",
    "primary_translation",
}
ERROR_EXTRACTION_FIELDS = {
    "status",
    "reason",
    "detail",
    "target_span",
    "primary_translation",
}
SUCCESS_STATUSES = {"OK", "ABSTAIN"}


class ReplayError(ValueError):
    """The paired evidence could not be produced without violating the contract."""


def _require(condition: Any, message: str) -> None:
    if not condition:
        raise ReplayError(message)


def sha256_file(path: Path) -> str:
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def _strict_json(data: bytes, label: str) -> Any:
    def object_pairs(items: list[tuple[str, Any]]) -> dict[str, Any]:
        result: dict[str, Any] = {}
        for key, value in items:
            if key in result:
                raise ReplayError(f"{label}: duplicate JSON key {key!r}")
            result[key] = value
        return result

    def invalid_constant(value: str) -> Any:
        raise ReplayError(f"{label}: invalid JSON constant {value}")

    try:
        return json.loads(
            data.decode("utf-8"),
            object_pairs_hook=object_pairs,
            parse_constant=invalid_constant,
        )
    except ReplayError:
        raise
    except (ValueError, UnicodeError) as error:
        raise ReplayError(f"{label}: invalid JSON: {error}") from error


# ---------------------------------------------------------------------------
# Adapter loading (R1.1)
# ---------------------------------------------------------------------------


def load_adapter(
    path: Path = ADAPTER_PATH, name: str = ADAPTER_MODULE_NAME
) -> ModuleType:
    """Load the adapter from the exact designated research source.

    The path is asserted against the constant before the file is read, the
    resolved path must be canonical, and any module already registered under the
    private name must have the same exact origin. No import path, PYTHONPATH or
    same-named module elsewhere can supply the adapter.
    """
    _require(
        path == ADAPTER_PATH,
        f"adapter path {path} is not the designated source {ADAPTER_PATH}",
    )
    try:
        resolved = path.resolve(strict=True)
    except OSError as error:
        raise ReplayError(f"adapter source cannot be resolved: {error}") from error
    _require(
        resolved == path,
        f"adapter path is not canonical: {resolved} != {path}",
    )
    _require(path.is_file(), f"adapter source missing at {path}")
    existing = sys.modules.get(name)
    if existing is not None:
        origin = getattr(existing, "__file__", None)
        _require(
            origin == str(ADAPTER_PATH),
            f"{name}: adapter module already imported from an unexpected origin "
            f"{origin!r}",
        )
        return existing
    data = path.read_bytes()
    spec = importlib.util.spec_from_file_location(name, path)
    if spec is None or spec.loader is None:
        raise ReplayError(f"{name}: cannot build a loader for {path}")
    module = importlib.util.module_from_spec(spec)
    sys.modules[name] = module
    try:
        exec(compile(data, str(path), "exec"), module.__dict__)
    except BaseException:
        sys.modules.pop(name, None)
        raise
    origin = getattr(module, "__file__", None)
    if origin != str(ADAPTER_PATH) or Path(origin).resolve(strict=True) != ADAPTER_PATH:
        sys.modules.pop(name, None)
        raise ReplayError(f"{name}: unexpected adapter origin {origin!r}")
    return module


A = load_adapter()


# ---------------------------------------------------------------------------
# Sealed baseline inventory (R1.2 / R1.3)
# ---------------------------------------------------------------------------


def load_seal(run_dir: Path) -> dict[str, str]:
    """Read the existing SHA256SUMS seal and verify every listed payload."""
    path = run_dir / "SHA256SUMS"
    _require(path.is_file(), f"baseline SHA256SUMS missing at {path}")
    entries: dict[str, str] = {}
    for number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), start=1):
        _require(line.strip(), f"SHA256SUMS line {number} is empty")
        parts = line.split("  ")
        _require(len(parts) == 2, f"SHA256SUMS line {number} is malformed")
        digest, name = parts
        _require(
            len(digest) == 64 and all(char in "0123456789abcdef" for char in digest),
            f"SHA256SUMS line {number} has an invalid digest",
        )
        relative = PurePosixPath(name)
        _require(
            not relative.is_absolute() and ".." not in relative.parts,
            f"SHA256SUMS line {number} escapes the run directory: {name}",
        )
        _require(name not in entries, f"SHA256SUMS lists {name} twice")
        entries[name] = digest
    _require(entries, f"baseline SHA256SUMS is empty at {path}")
    return entries


# macOS metadata is not evidence and may appear after a run; it is ignored in
# inventory comparisons but can never substitute a sealed payload.
METADATA_NAMES = {".DS_Store"}

REQUIRED_SEALED_FILES = ("records.jsonl", "summary.json")


def verify_seal(run_dir: Path, entries: Mapping[str, str]) -> set[str]:
    """Validate every sealed payload and identify unsealed extras.

    A sealed run lists every file the baseline relies on. Extra files that are
    not tensors (for example a later scoring view) may exist but are never
    trusted: they are returned so the manifest can record them. Every listed
    file must exist and match its hash; every required baseline file must be
    listed.
    """
    for name in REQUIRED_SEALED_FILES:
        _require(
            name in entries,
            f"baseline seal does not cover {name}",
        )
    for name, expected in entries.items():
        path = run_dir / name
        _require(path.is_file(), f"{name}: sealed file is missing")
        actual = sha256_file(path)
        _require(actual == expected, f"{name}: sealed payload hash mismatch")
    observed = {
        path.relative_to(run_dir).as_posix()
        for path in run_dir.rglob("*")
        if path.is_file()
        and path.relative_to(run_dir).as_posix() != "SHA256SUMS"
        and path.name not in METADATA_NAMES
    }
    extras = observed - set(entries)
    _require(
        not any(name.startswith("tensors/") for name in extras),
        "baseline has unsealed tensor files: " + ", ".join(sorted(extras)[:5]),
    )
    return extras


def read_baseline_rows(records_path: Path) -> list[dict[str, Any]]:
    _require(records_path.is_file(), f"baseline records missing at {records_path}")
    lines = records_path.read_text(encoding="utf-8").splitlines()
    _require(
        len(lines) == EXPECTED_CASES,
        f"baseline has {len(lines)} records, expected {EXPECTED_CASES}",
    )
    rows = [
        _strict_json(line.encode("utf-8"), f"records.jsonl line {number}")
        for number, line in enumerate(lines, start=1)
    ]
    for row in rows:
        _require(isinstance(row, Mapping), "each baseline record must be an object")
    ids = [row.get("case_id") for row in rows]
    _require(len(set(ids)) == len(ids), "duplicate baseline case IDs")
    for index, row in enumerate(rows, start=1):
        expected = f"{CASE_ID_PREFIX}{index:04d}"
        _require(
            row.get("case_id") == expected,
            f"case ID {row.get('case_id')!r} is out of sequence at row {index}",
        )
    return rows


def validate_summary(run_dir: Path, rows: Sequence[Mapping[str, Any]]) -> dict[str, Any]:
    """A complete sealed baseline has a summary that agrees with the records."""
    path = run_dir / "summary.json"
    _require(path.is_file(), f"baseline summary missing at {path}")
    summary = _strict_json(path.read_bytes(), "summary.json")
    _require(isinstance(summary, Mapping), "summary.json must be an object")
    _require(
        summary.get("cases") == EXPECTED_CASES,
        f"summary cases {summary.get('cases')!r} != {EXPECTED_CASES}",
    )
    _require(
        summary.get("records") == EXPECTED_CASES,
        f"summary records {summary.get('records')!r} != {EXPECTED_CASES}",
    )
    counts = summary.get("extraction_counts")
    _require(isinstance(counts, Mapping), "summary extraction_counts missing")
    _require(
        set(counts) == {"OK", "ABSTAIN", "ERROR"},
        f"summary extraction_counts keys differ: {sorted(counts)}",
    )
    for status, value in counts.items():
        _require(
            type(value) is int and value >= 0,
            f"summary extraction_counts[{status}] must be a non-negative integer",
        )
    _require(
        sum(counts.values()) == EXPECTED_CASES,
        "summary extraction_counts do not sum to all inputs",
    )
    observed = {"OK": 0, "ABSTAIN": 0, "ERROR": 0}
    for row in rows:
        status = row.get("extraction", {}).get("status")
        _require(
            status in observed,
            f"{row.get('case_id')}: unexpected extraction status {status!r}",
        )
        observed[status] += 1
    _require(
        dict(counts) == observed,
        f"summary extraction_counts {dict(counts)} != observed {observed}",
    )
    _require(
        summary.get("clean_room_certified") is False,
        "summary does not declare the baseline as not clean-room certified",
    )
    _require(
        summary.get("onnx_session_run_cap") == EXPECTED_CASES,
        "summary ONNX call cap differs from the frozen runner cap",
    )
    _require(
        summary.get("matching_replay_model_calls") == 0,
        "summary declares matching replay model calls",
    )
    observed_calls = 0
    for row in rows:
        calls = row.get("alignment", {}).get("onnx_session_run_calls")
        _require(
            type(calls) is int and calls in {0, 1},
            f"{row.get('case_id')}: invalid onnx_session_run_calls {calls!r}",
        )
        observed_calls += calls
    _require(
        summary.get("onnx_session_run_calls") == observed_calls,
        f"summary ONNX calls {summary.get('onnx_session_run_calls')!r} "
        f"!= observed {observed_calls}",
    )
    return summary


# ---------------------------------------------------------------------------
# Phase 1: validate the entire saved baseline
# ---------------------------------------------------------------------------


def _common_input_identity(row: Mapping[str, Any]) -> None:
    case_id = row["case_id"]
    _require(
        set(row) == A.RECORD_FIELDS,
        f"{case_id}: unexpected record fields "
        f"{sorted(set(row) ^ A.RECORD_FIELDS)}",
    )
    sentence = row["sentence"]
    _require(
        isinstance(sentence, str) and sentence,
        f"{case_id}: sentence missing",
    )
    _require(
        row["sentence_sha256"] == A.core.sha256_text(sentence),
        f"{case_id}: sentence hash mismatch",
    )
    _require(row["method"] == "inter", f"{case_id}: unexpected alignment method")
    _require(
        row["source_policy"] == "U-LONGEST",
        f"{case_id}: unexpected source policy",
    )
    _require(row["given_span"] is None, f"{case_id}: unexpected given span")
    _require(
        row["input_mode"] == "tap_only",
        f"{case_id}: unexpected input mode",
    )
    tap = row["tap"]
    span = A.core.parse_source_span(sentence, tap, "tap")
    tokens = A.core.tokenize(sentence)
    selected = A.core.overlapping_source_indices(tokens, span["start"], span["end"])
    _require(selected, f"{case_id}: tap overlaps no source token")
    _require(
        any(A.core.is_lexical(tokens[index]["surface"]) for index in selected),
        f"{case_id}: tap has no lexical source token",
    )
    projection = {"case_id": case_id, "sentence": sentence, "tap": tap}
    _require(
        row["input_record_sha256"]
        == hashlib.sha256(A.canonical_json(projection)).hexdigest(),
        f"{case_id}: input record hash mismatch",
    )
    _require(
        row["model_input_sha256"] == A.core.model_input_sha256(row),
        f"{case_id}: model input hash mismatch",
    )
    _validate_source_selection(row, tokens)


def _validate_source_selection(
    row: Mapping[str, Any], source_tokens: Sequence[Mapping[str, Any]]
) -> None:
    """Validate the frozen U-LONGEST selection recorded in the baseline."""
    case_id = row["case_id"]
    selection = row["source_selection"]
    _require(isinstance(selection, Mapping), f"{case_id}: source selection missing")
    status = selection.get("status")
    if status == "ERROR":
        _require(
            selection.get("selected_span") is None,
            f"{case_id}: failed source selection carries a span",
        )
        _require(
            isinstance(selection.get("reason"), str) and selection["reason"],
            f"{case_id}: failed source selection has no reason",
        )
        return
    _require(
        status in {"TAP_ONLY", "EXPRESSION_SELECTED", "AMBIGUOUS"},
        f"{case_id}: unexpected source selection status {status!r}",
    )
    span = A.core.parse_source_span(
        row["sentence"], selection["selected_span"], "selected source"
    )
    recomputed = A.core.overlapping_source_indices(
        source_tokens, span["start"], span["end"]
    )
    _require(recomputed, f"{case_id}: selected span overlaps no source token")
    declared = row["alignment"].get("selected_source_indices")
    if declared is not None:
        _require(
            A.validate_selected_indices(
                declared, len(source_tokens), f"{case_id} selected source"
            )
            == recomputed,
            f"{case_id}: selected source indices differ from the saved selection",
        )
    tap_indices = selection.get("tap_token_indices")
    _require(
        isinstance(tap_indices, list)
        and len(tap_indices) == 2
        and all(type(value) is int for value in tap_indices),
        f"{case_id}: invalid tap token indices",
    )
    _require(
        0 <= tap_indices[0] <= tap_indices[1] < len(source_tokens),
        f"{case_id}: tap token indices out of range",
    )
    candidates = selection.get("candidates")
    _require(isinstance(candidates, list), f"{case_id}: candidates must be a list")
    _require(
        selection.get("candidate_count") == len(candidates),
        f"{case_id}: candidate count does not match the candidate list",
    )


def _validate_mt(mt: Any, case_id: str) -> None:
    _require(isinstance(mt, Mapping), f"{case_id}: mt must be an object")
    status = mt.get("status")
    if status == "OK":
        _require(
            set(mt) == {
                "mt_text",
                "mt_sha256",
                "status",
                "mt_provenance",
                "probe_line",
                "probe_line_sha256",
            },
            f"{case_id}: unexpected MT fields",
        )
        _require(
            mt["mt_provenance"] == "bergamot_probe.translation",
            f"{case_id}: unexpected MT provenance",
        )
        _require(
            isinstance(mt["mt_text"], str)
            and A.core.sha256_text(mt["mt_text"]) == mt["mt_sha256"],
            f"{case_id}: MT hash mismatch",
        )
    else:
        _require(status == "ERROR", f"{case_id}: unexpected MT status {status!r}")
        _require(
            isinstance(mt.get("reason"), str) and mt["reason"],
            f"{case_id}: upstream MT failure has no reason",
        )


def _tensor_reference(
    tensors: Mapping[str, Any],
    index: int,
    tensor_root: Path,
    seal: Mapping[str, str],
    case_id: str,
) -> tuple[Path, dict[str, np.ndarray]]:
    """Verify one NPZ archive's file identity and recorded array inventory.

    Only file identity and the exact recorded inventory are checked here. This
    is shared by successful rows and by explicit upstream ERROR rows, whose
    persisted diagnostics may legitimately contain arrays the successful-feed
    contract would reject — including unusual feed names, shapes or dtypes. The
    strict successful-row invariants live in ``A.validate_record``.
    """
    _require(
        isinstance(tensors, Mapping)
        and set(tensors) == {"path", "sha256", "arrays"},
        f"{case_id}: tensor evidence is malformed",
    )
    arrays_metadata = tensors["arrays"]
    reference = f"tensors/{index:03d}.npz"
    _require(
        tensors["path"] == reference,
        f"{case_id}: tensor path {tensors['path']!r} != {reference!r}",
    )
    _require(
        reference in seal,
        f"{case_id}: tensor file {reference} is not covered by SHA256SUMS",
    )
    path = tensor_root / f"{index:03d}.npz"
    _require(path.is_file(), f"{case_id}: tensor file missing at {path}")
    actual = sha256_file(path)
    _require(
        actual == tensors["sha256"],
        f"{case_id}: tensor file hash mismatch",
    )
    _require(
        actual == seal[reference],
        f"{case_id}: sealed tensor hash mismatch",
    )
    _require(
        isinstance(arrays_metadata, Mapping),
        f"{case_id}: tensor array metadata missing",
    )
    try:
        with np.load(path, allow_pickle=False) as loaded:
            names = set(loaded.files)
            _require(
                set(arrays_metadata) == names,
                f"{case_id}: recorded array names {sorted(set(arrays_metadata))} "
                f"!= loaded {sorted(names)}",
            )
            _require(
                all(isinstance(name, str) and name for name in names),
                f"{case_id}: tensor archive has an invalid array name",
            )
            arrays = {name: loaded[name] for name in names}
    except ReplayError:
        raise
    except Exception as error:
        raise ReplayError(
            f"{case_id}: tensor archive cannot be read: {type(error).__name__}: {error}"
        ) from error
    for name, array in arrays.items():
        _require(
            isinstance(array, np.ndarray),
            f"{case_id}: {name} is not a readable ndarray diagnostic",
        )
        _require(
            all(type(size) is int and size >= 0 for size in array.shape),
            f"{case_id}: {name} has an invalid shape",
        )
    return path, arrays


def _verify_array_identity(
    metadata: Mapping[str, Any], arrays: Mapping[str, np.ndarray], case_id: str
) -> None:
    """Recompute recorded dtype/shape/content and require exact identity.

    This is the only array check applied to explicit ERROR diagnostics. It never
    requires successful-inference invariants (integer feed dtypes, a two-row
    batch, float32 slices or finite values); those are enforced separately by
    ``A.validate_record`` for successful rows, which is the frozen contract for
    that case class.
    """
    for name, entry in metadata.items():
        _require(isinstance(entry, Mapping), f"{case_id}: {name} metadata missing")
        shape = entry.get("shape")
        _require(
            isinstance(shape, list)
            and all(type(size) is int and size >= 0 for size in shape),
            f"{case_id}: {name} recorded shape is invalid",
        )
        _require(
            isinstance(entry.get("dtype"), str),
            f"{case_id}: {name} recorded dtype is invalid",
        )
        _require(
            isinstance(entry.get("sha256"), str),
            f"{case_id}: {name} recorded content hash is invalid",
        )
        _require(name in arrays, f"{case_id}: {name} array missing")
        array = arrays[name]
        _require(
            shape == list(array.shape),
            f"{case_id}: {name} shape {shape} != {array.shape}",
        )
        _require(
            entry["dtype"] == array.dtype.str,
            f"{case_id}: {name} dtype {entry['dtype']} != {array.dtype.str}",
        )
        _require(
            entry["sha256"] == hashlib.sha256(array.tobytes()).hexdigest(),
            f"{case_id}: {name} content hash mismatch",
        )


def _validate_success_row(
    row: Mapping[str, Any],
    index: int,
    tensor_root: Path,
    seal: Mapping[str, str],
) -> dict[str, Any]:
    case_id = row["case_id"]
    alignment = row["alignment"]
    _require(
        isinstance(alignment, Mapping),
        f"{case_id}: alignment missing",
    )
    _require(
        set(alignment) == A.ALIGNMENT_FIELDS,
        f"{case_id}: unexpected alignment fields "
        f"{sorted(set(alignment) ^ A.ALIGNMENT_FIELDS)}",
    )
    extraction = row["extraction"]
    _require(
        isinstance(extraction, Mapping)
        and set(extraction) == EXTRACTION_FIELDS,
        f"{case_id}: incomplete saved extraction",
    )
    _require(
        extraction["status"] in SUCCESS_STATUSES,
        f"{case_id}: unexpected success status {extraction['status']!r}",
    )
    _validate_mt(row["mt"], case_id)
    _require(
        row["mt"]["status"] == "OK",
        f"{case_id}: successful row has no accepted MT",
    )
    tensors = alignment["tensors"]
    _require(
        isinstance(tensors, Mapping)
        and set(tensors) == {"path", "sha256", "arrays"},
        f"{case_id}: tensor evidence is incomplete",
    )
    path, arrays = _tensor_reference(
        tensors, index, tensor_root, seal, case_id
    )
    _verify_array_identity(tensors["arrays"], arrays, case_id)
    case = A.validate_record(row, arrays)
    sim = A.similarity_matrix(case["source_post"], case["target_post"])
    pairs, links = A.mutual_argmax(
        sim,
        case["source_map"],
        case["target_map"],
        len(case["source_tokens"]),
        len(case["target_tokens"]),
    )
    _require(
        pairs == case["word_inter_pairs"],
        f"{case_id}: saved word pairs do not replay from the saved vectors",
    )
    _require(
        links == case["bpe_inter_pairs"],
        f"{case_id}: saved BPE links do not replay from the saved vectors",
    )
    baseline = A.extract(
        case["mt_text"],
        case["target_tokens"],
        pairs,
        len(case["source_tokens"]),
        case["selected_source_indices"],
    )
    _require(
        baseline == extraction,
        f"{case_id}: saved extraction does not reproduce from the saved vectors",
    )
    return {
        "case_id": case_id,
        "row": row,
        "case": case,
        "sim": sim,
        "baseline_pairs": pairs,
        "baseline_links": links,
        "baseline_extraction": baseline,
        "upstream_failure": False,
        "tensor_file": path.name,
    }


def _validate_error_row(
    row: Mapping[str, Any],
    index: int,
    tensor_root: Path,
    seal: Mapping[str, str],
) -> dict[str, Any]:
    """Validate an explicit upstream failure, including partial evidence."""
    case_id = row["case_id"]
    extraction = row["extraction"]
    _require(isinstance(extraction, Mapping), f"{case_id}: extraction missing")
    _require(
        set(extraction) <= ERROR_EXTRACTION_FIELDS,
        f"{case_id}: unexpected failure extraction fields "
        f"{sorted(set(extraction) - ERROR_EXTRACTION_FIELDS)}",
    )
    _require(
        {"status", "reason", "target_span", "primary_translation"} <= set(extraction),
        f"{case_id}: incomplete failure extraction",
    )
    _require(
        extraction["status"] == "ERROR",
        f"{case_id}: failure row status is not ERROR",
    )
    _require(
        isinstance(extraction["reason"], str) and extraction["reason"],
        f"{case_id}: failure row has no reason",
    )
    _require(
        extraction["target_span"] is None and extraction["primary_translation"] is None,
        f"{case_id}: failure row carries a target span or primary translation",
    )
    if "detail" in extraction:
        _require(
            isinstance(extraction["detail"], str),
            f"{case_id}: failure detail must be a string",
        )
    _validate_mt(row["mt"], case_id)
    alignment = row["alignment"]
    _require(isinstance(alignment, Mapping), f"{case_id}: alignment missing")
    _require(
        set(alignment) <= A.ALIGNMENT_FIELDS,
        f"{case_id}: unexpected alignment fields "
        f"{sorted(set(alignment) - A.ALIGNMENT_FIELDS)}",
    )
    calls = alignment.get("onnx_session_run_calls")
    _require(
        type(calls) is int and calls in {0, 1},
        f"{case_id}: invalid onnx_session_run_calls {calls!r}",
    )
    # Partial derived evidence is validated against its recorded identity when
    # both sides are available. Successful-row shapes are never required here.
    source_tokens = alignment.get("source_tokens")
    if source_tokens is not None:
        _require(
            source_tokens == A.core.tokenize(row["sentence"]),
            f"{case_id}: partial source tokenization mismatch",
        )
    target_tokens = alignment.get("target_tokens")
    if target_tokens is not None:
        _require(
            row["mt"].get("status") == "OK"
            and row["mt"].get("mt_text") is not None
            and target_tokens == A.core.tokenize(row["mt"]["mt_text"]),
            f"{case_id}: partial target tokenization mismatch",
        )
    groups = alignment.get("bpe_groups")
    maps = alignment.get("bpe_to_word")
    if groups is not None or maps is not None:
        _require(
            isinstance(groups, list) and isinstance(maps, list)
            and len(groups) == len(maps) == 2,
            f"{case_id}: partial BPE groups are incomplete",
        )
        if source_tokens is not None and target_tokens is not None:
            _require(
                [
                    A.flatten_bpe_groups(groups[0], len(source_tokens), f"{case_id} source"),
                    A.flatten_bpe_groups(groups[1], len(target_tokens), f"{case_id} target"),
                ]
                == maps,
                f"{case_id}: partial BPE maps differ from bpe_groups",
            )
    words = alignment.get("word_inter_pairs")
    if words is not None and source_tokens is not None and target_tokens is not None:
        A.validate_pairs(
            words, len(source_tokens), len(target_tokens), f"{case_id} partial word pairs"
        )
    links = alignment.get("bpe_inter_pairs")
    if links is not None and maps is not None:
        A.validate_pairs(links, len(maps[0]), len(maps[1]), f"{case_id} partial BPE pairs")
    encoded = alignment.get("encoded_word_ids")
    if encoded is not None:
        _require(
            isinstance(encoded, list) and len(encoded) == 2
            and all(isinstance(side, list) for side in encoded),
            f"{case_id}: partial encoded word IDs are malformed",
        )

    tensors = alignment.get("tensors")
    if tensors is None:
        return {
            "case_id": case_id,
            "row": row,
            "upstream_failure": True,
            "tensor_file": None,
        }
    path, arrays = _tensor_reference(tensors, index, tensor_root, seal, case_id)
    _verify_array_identity(tensors["arrays"], arrays, case_id)
    return {
        "case_id": case_id,
        "row": row,
        "upstream_failure": True,
        "tensor_file": path.name,
    }


def _verify_tensor_inventory(
    tensor_root: Path, entries: Sequence[Mapping[str, Any]], seal: Mapping[str, str]
) -> None:
    _require(
        tensor_root.is_dir(),
        f"tensor directory missing at {tensor_root}",
    )
    _require(
        tensor_root.resolve(strict=True) == tensor_root,
        f"tensor directory is not canonical: {tensor_root}",
    )
    referenced = {
        alignment_reference
        for entry in entries
        if (alignment_reference := entry.get("tensor_file")) is not None
    }
    observed = {
        path.name
        for path in tensor_root.iterdir()
        if path.is_file() and path.name not in METADATA_NAMES
    }
    _require(
        not any(path.is_dir() for path in tensor_root.iterdir()),
        f"unexpected subdirectory in {tensor_root}",
    )
    _require(
        observed == referenced,
        "tensor files do not match the sealed baseline references: "
        f"unreferenced {sorted(observed - referenced)[:5]}, "
        f"missing {sorted(referenced - observed)[:5]}",
    )
    for name in referenced:
        _require(
            f"tensors/{name}" in seal,
            f"tensors/{name}: tensor file is not covered by SHA256SUMS",
        )


def load_baseline(
    records_path: Path, tensor_root: Path
) -> list[dict[str, Any]]:
    """Phase 1: validate the entire saved baseline before any candidate work.

    Returns ``(entries, unsealed_extras)``. The expected input identity is the
    module-level frozen constant; it is read at call time so tests can
    substitute a synthetic one without a production bypass parameter. Adapter
    evidence failures are surfaced as ``ReplayError`` so the replay contract has
    one failure type.
    """
    try:
        return _load_baseline(records_path, tensor_root)
    except ReplayError:
        raise
    except (A.EvidenceError, A.core.InputError, A.core.InvalidEvidence) as error:
        raise ReplayError(f"baseline evidence rejected: {error}") from error


def _load_baseline(
    records_path: Path, tensor_root: Path
) -> list[dict[str, Any]]:
    records_path = records_path.resolve()
    tensor_root = tensor_root.resolve()
    run_dir = records_path.parent
    _require(
        records_path.name == "records.jsonl",
        f"baseline records must be records.jsonl, got {records_path.name}",
    )
    _require(
        tensor_root == run_dir / "tensors",
        f"tensor directory {tensor_root} is not the baseline run's tensors directory",
    )
    _require(
        not (run_dir / "fatal-error.json").exists(),
        "baseline is fatally interrupted: fatal-error.json is present",
    )
    seal = load_seal(run_dir)
    unsealed_extras = verify_seal(run_dir, seal)
    rows = read_baseline_rows(records_path)
    aggregate = A.input_aggregate_sha256(rows)
    _require(
        aggregate == INPUT_SHA256,
        f"baseline input aggregate {aggregate} != {INPUT_SHA256}",
    )
    validate_summary(run_dir, rows)

    entries: list[dict[str, Any]] = []
    for index, row in enumerate(rows, start=1):
        _common_input_identity(row)
        status = row["extraction"].get("status")
        if status == "ERROR":
            entries.append(_validate_error_row(row, index, tensor_root, seal))
        else:
            entries.append(_validate_success_row(row, index, tensor_root, seal))
    _require(
        len(entries) == EXPECTED_CASES,
        f"phase 1 validated {len(entries)} rows, expected {EXPECTED_CASES}",
    )
    _verify_tensor_inventory(tensor_root, entries, seal)
    return entries, unsealed_extras


# ---------------------------------------------------------------------------
# Phase 2: paired candidate replay and complete evidence
# ---------------------------------------------------------------------------


def require_output_free(path: Path, private: Path | None = None) -> Path:
    """Require a new direct child of the private artifact root.

    The paired evidence is text-bearing, so it must never be written outside the
    ignored private directory; an existing path is rejected, never overwritten.
    ``private`` is read at call time so a test can substitute a temporary root.
    """
    private = PRIVATE if private is None else private
    _require(
        private.is_dir() and private.resolve(strict=True) == private,
        f"private output root is unavailable: {private}",
    )
    _require(
        path.parent == private,
        f"output {path} must be a new direct child of {private}",
    )
    _require(path.resolve() == path, f"output path is not canonical: {path}")
    _require(not path.exists(), f"output already exists: {path}")
    return path


def _input_evidence(row: Mapping[str, Any]) -> dict[str, Any]:
    return {
        "sentence": row["sentence"],
        "sentence_sha256": row["sentence_sha256"],
        "tap": row["tap"],
        "input_record_sha256": row["input_record_sha256"],
        "model_input_sha256": row["model_input_sha256"],
        "input_mode": row["input_mode"],
        "given_span": row["given_span"],
    }


def _failure_evidence(entry: Mapping[str, Any]) -> dict[str, Any]:
    row = entry["row"]
    extraction = row["extraction"]
    preserved = {
        "status": extraction["status"],
        "reason": extraction["reason"],
        "target_span": extraction["target_span"],
        "primary_translation": extraction["primary_translation"],
    }
    if "detail" in extraction:
        preserved["detail"] = extraction["detail"]
    alignment = row["alignment"]
    tensors = alignment.get("tensors")
    diagnostics = None
    if tensors is not None:
        # Recorded, identity-checked diagnostic inventory. Shapes and dtypes are
        # reported as saved and are deliberately not held to successful-feed
        # invariants: this row ended in ERROR before that contract applied.
        diagnostics = {
            "path": tensors["path"],
            "sha256": tensors["sha256"],
            "arrays": {
                name: {
                    "shape": list(metadata["shape"]),
                    "dtype": metadata["dtype"],
                    "sha256": metadata["sha256"],
                }
                for name, metadata in tensors["arrays"].items()
            },
        }
    return {
        "case_id": row["case_id"],
        "input": _input_evidence(row),
        "source_selection": row["source_selection"],
        "upstream_failure": True,
        "onnx_session_run_calls": alignment.get("onnx_session_run_calls"),
        "partial_tensor_evidence": diagnostics,
        "baseline_word_pairs": None,
        "candidate_word_pairs": None,
        "bpe_inter_pairs": None,
        "added_edges": [],
        "added_edges_relevant_to_selection": [],
        "recovery_audit": [],
        "baseline_extraction": preserved,
        "candidate_extraction": dict(preserved),
        "baseline_primary_translation": None,
        "candidate_primary_translation": None,
        "baseline_status": "ERROR",
        "candidate_status": "ERROR",
        "baseline_reason": extraction["reason"],
        "candidate_reason": extraction["reason"],
        "changed_status": False,
        "changed_primary": False,
    }


def _success_evidence(entry: Mapping[str, Any]) -> dict[str, Any]:
    row = entry["row"]
    case = entry["case"]
    baseline_pairs = entry["baseline_pairs"]
    baseline = entry["baseline_extraction"]
    added, audit = A.recover_unowned_targets(
        entry["sim"],
        case["source_tokens"],
        case["target_tokens"],
        case["source_map"],
        case["target_map"],
        baseline_pairs,
    )
    candidate_pairs = A.candidate_pairs(baseline_pairs, added)
    _require(
        all(list(pair) in candidate_pairs for pair in baseline_pairs),
        f"{case['case_id']}: an original pair was dropped by the candidate",
    )
    _require(
        len(candidate_pairs) == len(baseline_pairs) + len(added),
        f"{case['case_id']}: candidate added a duplicate pair",
    )
    owned_before = {target for _, target in baseline_pairs}
    added_targets = [target for _, target in added]
    _require(
        len(set(added_targets)) == len(added_targets),
        f"{case['case_id']}: duplicate target in one recovery pass",
    )
    for source, target in added:
        _require(
            target not in owned_before,
            f"{case['case_id']}: an owned target was reassigned",
        )
        _require(
            A.core.is_lexical(case["target_tokens"][target]["surface"]),
            f"{case['case_id']}: punctuation acquired an owner",
        )
    candidate = A.extract(
        case["mt_text"],
        case["target_tokens"],
        candidate_pairs,
        len(case["source_tokens"]),
        case["selected_source_indices"],
    )
    baseline_primary = baseline["primary_translation"]
    candidate_primary = candidate["primary_translation"]
    relevant = [pair for pair in added if pair[0] in case["selected_source_indices"]]
    return {
        "case_id": case["case_id"],
        "input": _input_evidence(row),
        "source_selection": row["source_selection"],
        "selected_source_indices": list(case["selected_source_indices"]),
        "sentence": row["sentence"],
        "mt_text": case["mt_text"],
        "source_tokens": case["source_tokens"],
        "target_tokens": case["target_tokens"],
        "upstream_failure": False,
        "bpe_inter_pairs": entry["baseline_links"],
        "baseline_word_pairs": baseline_pairs,
        "candidate_word_pairs": candidate_pairs,
        "baseline_word_pairs_sha256": A.pair_digest(baseline_pairs),
        "candidate_word_pairs_sha256": A.pair_digest(candidate_pairs),
        "added_edges": added,
        "added_edges_relevant_to_selection": relevant,
        "recovery_audit": audit,
        "baseline_extraction": baseline,
        "candidate_extraction": candidate,
        "baseline_primary_translation": baseline_primary,
        "candidate_primary_translation": candidate_primary,
        "baseline_status": baseline["status"],
        "candidate_status": candidate["status"],
        "baseline_reason": baseline["abstention_reason"],
        "candidate_reason": candidate["abstention_reason"],
        "baseline_target_span": baseline["target_span"],
        "candidate_target_span": candidate["target_span"],
        "changed_status": baseline["status"] != candidate["status"],
        "changed_primary": baseline_primary != candidate_primary,
    }


def _write_seal(output_dir: Path, names: Sequence[str]) -> None:
    with (output_dir / "SHA256SUMS").open("x", encoding="utf-8") as stream:
        for name in names:
            stream.write(f"{sha256_file(output_dir / name)}  {name}\n")


def replay(
    records_path: Path,
    tensor_dir: Path,
    output_dir: Path,
    *,
    provider: Any = None,
) -> dict[str, Any]:
    """Run the complete paired replay with a strict two-phase gate.

    ``provider`` exists only to reject injection: the replay is model-free and
    must stay that way. There is deliberately no row limit and no partial-output
    path; every successful call produces all 240 rows or raises.
    """
    if provider is not None:
        raise ReplayError("candidate replay accepts no provider; it must stay model-free")
    require_output_free(output_dir)

    # Phase 1: the whole baseline, before the first Recovery call.
    entries, unsealed_extras = load_baseline(records_path, tensor_dir)
    _require(
        len(entries) == EXPECTED_CASES,
        f"baseline validation produced {len(entries)} rows",
    )

    # Phase 2: Recovery only after Phase 1 passed for the complete baseline.
    paired = []
    try:
        for entry in entries:
            if entry["upstream_failure"]:
                paired.append(_failure_evidence(entry))
            else:
                paired.append(_success_evidence(entry))
    except ReplayError:
        raise
    except (A.EvidenceError, A.core.InputError, A.core.InvalidEvidence) as error:
        raise ReplayError(f"candidate evidence rejected: {error}") from error
    _require(
        len(paired) == EXPECTED_CASES,
        f"candidate replay produced {len(paired)} rows, expected {EXPECTED_CASES}",
    )
    _require(
        [row["case_id"] for row in paired]
        == [f"{CASE_ID_PREFIX}{index:04d}" for index in range(1, EXPECTED_CASES + 1)],
        "paired evidence is not in the frozen input order",
    )

    successes = [row for row in paired if not row["upstream_failure"]]
    failures = [row for row in paired if row["upstream_failure"]]
    failure_reasons: dict[str, int] = {}
    for row in failures:
        reason = row["baseline_reason"]
        failure_reasons[reason] = failure_reasons.get(reason, 0) + 1
    counts = {
        "rows": len(paired),
        "success_rows": len(successes),
        "upstream_failures": len(failures),
        "baseline_ok": sum(row["baseline_status"] == "OK" for row in successes),
        "baseline_abstain": sum(row["baseline_status"] == "ABSTAIN" for row in successes),
        "candidate_ok": sum(row["candidate_status"] == "OK" for row in successes),
        "candidate_abstain": sum(
            row["candidate_status"] == "ABSTAIN" for row in successes
        ),
        "changed_status": sum(row["changed_status"] for row in successes),
        "changed_primary": sum(row["changed_primary"] for row in successes),
        "added_edges": sum(len(row["added_edges"]) for row in successes),
        "rows_with_added_edges": sum(bool(row["added_edges"]) for row in successes),
        "recovered_targets": sum(
            audit["status"] == "ADDED"
            for row in successes
            for audit in row["recovery_audit"]
        ),
        "rejected_targets": sum(
            audit["status"] == "REJECTED"
            for row in successes
            for audit in row["recovery_audit"]
        ),
    }
    _require(
        counts["success_rows"] + counts["upstream_failures"] == EXPECTED_CASES,
        "paired row accounting is incomplete",
    )

    records = b"".join(A.canonical_json(row) + b"\n" for row in paired)
    output_dir.mkdir(mode=0o700)
    try:
        (output_dir / "paired-records.jsonl").write_bytes(records)
        manifest = {
            "schema": SCHEMA,
            "task": "RECOVERY-INDEPENDENT-DEV-01",
            "stage": "candidate-replay",
            "inputs": EXPECTED_CASES,
            "rows": len(paired),
            "input_sha256": INPUT_SHA256,
            "baseline": {
                "records_sha256": sha256_file(records_path.resolve()),
                "sha256sums_sha256": sha256_file(records_path.resolve().parent / "SHA256SUMS"),
                "complete": True,
                "validated_rows": len(entries),
                "success_rows": counts["success_rows"],
                "upstream_failures": counts["upstream_failures"],
                "upstream_failure_reasons": dict(sorted(failure_reasons.items())),
                "unsealed_extras": sorted(unsealed_extras),
            },
            "counts": counts,
            "evidence": {
                "paired_records_sha256": hashlib.sha256(records).hexdigest(),
                "rows": len(paired),
                "text_bearing": True,
                "privacy": "private artifact only; never publish this file",
            },
            "inference": {
                "bergamot_calls": 0,
                "onnx_sessions": 0,
                "models_loaded": 0,
                "source": "saved baseline vectors only",
            },
            "provider_injected": False,
        }
        (output_dir / "paired-summary.json").write_text(
            json.dumps(manifest, indent=2, ensure_ascii=False) + "\n",
            encoding="utf-8",
        )
        _write_seal(output_dir, ("paired-records.jsonl", "paired-summary.json"))
    except BaseException:
        # A failed write must not leave a plausible partial dataset behind.
        for child in output_dir.rglob("*"):
            if child.is_file():
                child.unlink()
        for child in sorted(output_dir.rglob("*"), reverse=True):
            if child.is_dir():
                child.rmdir()
        output_dir.rmdir()
        raise
    return manifest


def main(argv: Sequence[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--records", type=Path, required=True)
    parser.add_argument("--tensors", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args(argv)
    try:
        manifest = replay(args.records, args.tensors, args.output)
    except ReplayError as error:
        print(f"replay refused: {error}", file=sys.stderr)
        return 1

    print(json.dumps(manifest["counts"], ensure_ascii=False))
    return 0


if __name__ == "__main__":
    sys.exit(main())
