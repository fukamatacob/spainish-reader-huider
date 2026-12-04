#!/usr/bin/env python3
"""ANCHORED-TARGET-SPAN-01 — anchored target-span extension over saved vectors.

One structurally constrained candidate. Unlike global Recovery, it may only
extend an existing valid target span, and never admits a disconnected target
component or fills an unsupported lexical gap.

Algorithm (fixed, no parameters):

1. Reproduce the original Mutual ArgMax + U-LONGEST baseline.
2. A baseline row that is not OK keeps its baseline outcome unchanged.
3. For a baseline OK row, obtain proposals from the immutable
   ``recover_unowned_targets`` function.
4. Keep only proposals whose source endpoint is in the original selected source
   indices.
5. Work in lexical-target order using ``core.is_lexical``. Punctuation is not a
   lexical gap.
6. Let B be the lexical tokens retained by the baseline extraction and P the
   target endpoints of eligible proposals. In B union P take the maximal
   consecutive lexical component that contains B.
7. Admit only proposals whose target lies in that component.
8. Merge admitted edges with the complete original pair set and run the
   unchanged extractor with the original selected source indices.

Every original alignment edge is preserved. There is no reassignment, no gap
filling and no fallback: an OK baseline that becomes non-OK is an invariant
violation and stops the run.

This module never loads a model. It reuses the accepted R2 baseline validation
and the saved SEMDEV-03 vectors only.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import sys
from pathlib import Path
from typing import Any, Mapping, Sequence

import numpy as np

HERE = Path(__file__).resolve().parent
EXPERIMENT_ROOT = HERE.parent
RECOVERY_DIR = EXPERIMENT_ROOT / "recovery-independent-dev-01"

# The accepted R2 replay module is loaded by explicit path so this experiment
# reuses its baseline validation, adapter load and extractor unchanged, without
# editing or re-implementing any of them.
REPLAY_MODULE_NAME = "anchored_span_accepted_r2_replay"

# --- Dataset identity (single static profile, no configuration) -------------
# The same profile the runner and the accepted replay load, so all three
# modules agree on the dataset identity by construction.
IDENTITY_PATH = EXPERIMENT_ROOT / "semdev03_identity.py"
IDENTITY_MODULE_NAME = "anchored_independent_dev_identity"


def _identity_origin(path=IDENTITY_PATH):
    """The canonical profile path derived by this module, resolved once."""
    return Path(path).resolve()


def _load_identity(path=IDENTITY_PATH):
    import importlib.util

    origin = _identity_origin(path)
    existing = sys.modules.get(IDENTITY_MODULE_NAME)
    if existing is not None:
        # Verify the actual origin here, not via the module's own method: a
        # foreign module could otherwise vouch for itself.
        actual = getattr(existing, "__file__", None)
        if actual is None or Path(actual).resolve() != origin:
            raise AnchoredError(
                f"{IDENTITY_MODULE_NAME}: already loaded from {actual!r}, "
                f"expected {str(origin)!r}"
            )
        return existing
    if not origin.is_file():
        raise AnchoredError(f"identity profile missing at {origin}")
    spec = importlib.util.spec_from_file_location(IDENTITY_MODULE_NAME, origin)
    if spec is None or spec.loader is None:
        raise AnchoredError("cannot build identity loader")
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
        raise AnchoredError(
            f"{IDENTITY_MODULE_NAME}: loaded from {actual!r}, "
            f"expected {str(origin)!r}"
        )
    return module


IDENTITY = None  # bound below, after the error classes exist

REASON_UNSELECTED_SOURCE = "UNSELECTED_SOURCE_WORD"
REASON_DISCONNECTED = "DISCONNECTED_TARGET_COMPONENT"
REASON_OUTSIDE_COMPONENT = "OUTSIDE_ANCHORED_COMPONENT"


class AnchoredError(ValueError):
    """The experiment contract could not be honoured."""


class InvariantViolation(AnchoredError):
    """An originally OK baseline case became non-OK: a blocker, not a fallback."""


def _require(condition: Any, message: str) -> None:
    if not condition:
        raise AnchoredError(message)


# Bound after AnchoredError exists so a missing or foreign profile fails with
# this module's own error type.
IDENTITY = _load_identity()
DATASET_ID = IDENTITY.DATASET_ID
SCHEMA = IDENTITY.PAIRED_SCHEMA
TASK = "ANCHORED-INDEPENDENT-DEV-01"
EXPECTED_CASES = IDENTITY.EXPECTED_CASES
CASE_ID_PREFIX = IDENTITY.CASE_ID_PREFIX
INPUT_SHA256 = IDENTITY.INPUT_SHA256
PRIVATE = IDENTITY.PRIVATE


def _load_accepted_replay():
    import importlib.util

    path = RECOVERY_DIR / "replay_candidate.py"
    _require(path.is_file(), f"accepted replay module missing at {path}")
    _require(
        path.resolve(strict=True) == path,
        f"accepted replay path is not canonical: {path}",
    )
    existing = sys.modules.get(REPLAY_MODULE_NAME)
    if existing is not None:
        _require(
            getattr(existing, "__file__", None) == str(path),
            f"{REPLAY_MODULE_NAME}: already imported from an unexpected origin",
        )
        return existing
    spec = importlib.util.spec_from_file_location(REPLAY_MODULE_NAME, path)
    _require(spec is not None and spec.loader is not None, "cannot build replay loader")
    module = importlib.util.module_from_spec(spec)
    sys.modules[REPLAY_MODULE_NAME] = module
    try:
        exec(compile(path.read_bytes(), str(path), "exec"), module.__dict__)
    except BaseException:
        sys.modules.pop(REPLAY_MODULE_NAME, None)
        raise
    _require(
        getattr(module, "__file__", None) == str(path),
        f"{REPLAY_MODULE_NAME}: unexpected import origin",
    )
    return module


R = _load_accepted_replay()
A = R.A
core = A.core


# ---------------------------------------------------------------------------
# Anchored extension
# ---------------------------------------------------------------------------


def lexical_target_positions(
    target_tokens: Sequence[Mapping[str, Any]],
) -> list[int]:
    """Token positions of lexical target words, in ascending token order."""
    positions: list[int] = []
    for position, token in enumerate(target_tokens):
        _require(
            token.get("index") == position,
            f"target token index {token.get('index')!r} != position {position}",
        )
        if core.is_lexical(token["surface"]):
            positions.append(position)
    return positions


def baseline_lexical_anchor(
    target_tokens: Sequence[Mapping[str, Any]],
    baseline_extraction: Mapping[str, Any],
) -> list[int]:
    """B: the lexical target tokens retained by the baseline extraction."""
    lexical = set(lexical_target_positions(target_tokens))
    retained = list(baseline_extraction["retained_target_indices"])
    _require(retained, "OK baseline has no retained target indices")
    anchor = [position for position in retained if position in lexical]
    _require(anchor, "OK baseline retains no lexical target token")
    _require(
        anchor == sorted(anchor),
        "baseline retained indices are not ascending",
    )
    return anchor


def anchored_component(
    target_tokens: Sequence[Mapping[str, Any]],
    anchor: Sequence[int],
    proposal_targets: Sequence[int],
) -> tuple[list[int], dict[str, Any]]:
    """Maximal consecutive lexical component containing the anchor.

    Returns the component (token positions, ascending) and a text-free
    diagnostic describing why it stopped on each side.
    """
    lexical = lexical_target_positions(target_tokens)
    position_of = {token: order for order, token in enumerate(lexical)}
    for token in anchor:
        _require(token in position_of, f"anchor token {token} is not lexical")
    anchor_orders = [position_of[token] for token in anchor]
    _require(
        anchor_orders == list(range(anchor_orders[0], anchor_orders[-1] + 1)),
        "baseline anchor is not contiguous in lexical-target order",
    )
    members = {position_of[token] for token in proposal_targets if token in position_of}
    low = anchor_orders[0]
    high = anchor_orders[-1]
    left_stop = None
    while low - 1 >= 0 and (low - 1) in members:
        low -= 1
    if low - 1 >= 0:
        left_stop = {"token": lexical[low - 1], "in_union": (low - 1) in members}
    right_stop = None
    while high + 1 < len(lexical) and (high + 1) in members:
        high += 1
    if high + 1 < len(lexical):
        right_stop = {"token": lexical[high + 1], "in_union": (high + 1) in members}
    component = lexical[low : high + 1]
    diagnostics = {
        "lexical_target_tokens": lexical,
        "anchor_lexical_orders": [anchor_orders[0], anchor_orders[-1]],
        "component_lexical_orders": [low, high],
        "component_target_tokens": component,
        "extended_left": low < anchor_orders[0],
        "extended_right": high > anchor_orders[-1],
        "left_boundary": left_stop,
        "right_boundary": right_stop,
    }
    return component, diagnostics


def propose_edges(
    case: Mapping[str, Any],
    baseline_pairs: Sequence[Sequence[int]],
) -> tuple[list[list[int]], list[dict[str, Any]]]:
    """Run the immutable Recovery pass and classify every proposal."""
    added, audit = A.recover_unowned_targets(
        case["sim"] if "sim" in case else case["similarity"],
        case["source_tokens"],
        case["target_tokens"],
        case["source_map"],
        case["target_map"],
        baseline_pairs,
    )
    return [list(edge) for edge in added], audit


def anchored_candidate(
    target_tokens: Sequence[Mapping[str, Any]],
    baseline_extraction: Mapping[str, Any],
    selected_source_indices: Sequence[int],
    proposed_edges: Sequence[Sequence[int]],
) -> dict[str, Any]:
    """Apply the fixed anchored extension rule to classified proposals."""
    selected = set(int(index) for index in selected_source_indices)
    eligible: list[list[int]] = []
    rejected: list[dict[str, Any]] = []
    for edge in proposed_edges:
        source, target = int(edge[0]), int(edge[1])
        if source not in selected:
            rejected.append(
                {
                    "edge": [source, target],
                    "reason": REASON_UNSELECTED_SOURCE,
                }
            )
            continue
        eligible.append([source, target])

    anchor = baseline_lexical_anchor(target_tokens, baseline_extraction)
    component, diagnostics = anchored_component(
        target_tokens, anchor, [target for _, target in eligible]
    )
    component_set = set(component)
    admitted: list[list[int]] = []
    for edge in eligible:
        if edge[1] in component_set:
            admitted.append(edge)
        else:
            rejected.append(
                {
                    "edge": list(edge),
                    "reason": REASON_OUTSIDE_COMPONENT,
                }
            )
    admitted.sort()
    rejected.sort(key=lambda item: (item["edge"], item["reason"]))
    return {
        "anchor_target_tokens": anchor,
        "anchored_component": component,
        "component_diagnostics": diagnostics,
        "eligible_edges": eligible,
        "admitted_edges": admitted,
        "rejected_proposals": rejected,
    }


def candidate_pairs(
    baseline_pairs: Sequence[Sequence[int]], admitted: Sequence[Sequence[int]]
) -> list[list[int]]:
    """Union of original and admitted edges; every original edge preserved."""
    merged = {(int(source), int(target)) for source, target in baseline_pairs}
    for source, target in admitted:
        merged.add((int(source), int(target)))
    pairs = [[source, target] for source, target in sorted(merged)]
    missing = [
        list(pair)
        for pair in baseline_pairs
        if [int(pair[0]), int(pair[1])] not in pairs
    ]
    _require(not missing, f"original edges were dropped: {missing[:3]}")
    _require(
        len(pairs) == len(baseline_pairs) + len(admitted),
        "an admitted edge duplicated an existing edge",
    )
    return pairs


def failure_case(entry: Mapping[str, Any]) -> dict[str, Any]:
    """Preserve an accepted R2 upstream failure; never propose or extract.

    An accepted R2 failure entry carries only ``case_id``, ``row``,
    ``upstream_failure``, ``tensor_file`` and ``baseline_word_pairs: None``;
    ``onnx_session_run_calls`` and ``partial_tensor_evidence`` are present when
    the runner persisted diagnostics. There is no ``baseline_extraction`` key,
    no ``baseline_pairs`` and usually no selected source indices or tensors, so
    this path must not read success-only fields.

    The preserved extraction and reason are produced by the accepted R2
    ``_failure_evidence`` itself, so the failure contract is not re-implemented.
    """
    failure = R._failure_evidence(entry)
    preserved = failure["baseline_extraction"]
    return {
        "case_id": failure["case_id"],
        "input": failure["input"],
        "source_selection": failure["source_selection"],
        "upstream_failure": True,
        "baseline_status": "ERROR",
        "candidate_status": "ERROR",
        "baseline_extraction": preserved,
        "candidate_extraction": failure["candidate_extraction"],
        "baseline_primary_translation": None,
        "candidate_primary_translation": None,
        "baseline_target_span": preserved.get("target_span"),
        "candidate_target_span": preserved.get("target_span"),
        "selected_source_indices": list(case_selection(entry)),
        "baseline_word_pairs": None,
        "candidate_word_pairs": None,
        "proposed_edges": [],
        "admitted_edges": [],
        "rejected_proposals": [],
        "anchor_target_tokens": [],
        "anchored_component": [],
        "component_diagnostics": None,
        "recovery_audit": [],
        "added_edges": [],
        "changed_status": False,
        "changed_primary": False,
        "candidate_attempted": False,
        "baseline_reason": failure["baseline_reason"],
        "candidate_reason": failure["candidate_reason"],
        "onnx_session_run_calls": failure["onnx_session_run_calls"],
        "partial_tensor_evidence": failure["partial_tensor_evidence"],
        "tensor_file": entry.get("tensor_file"),
    }


def run_case(entry: Mapping[str, Any]) -> dict[str, Any]:
    """Produce one anchored paired row from one validated baseline entry."""
    row = entry["row"]
    if entry.get("upstream_failure"):
        # Checked first: a real R2 failure entry has no success-only fields.
        return failure_case(entry)

    case_id = row["case_id"]
    baseline_extraction = entry["baseline_extraction"]
    baseline_status = baseline_extraction["status"]
    baseline_pairs = entry["baseline_pairs"]
    if baseline_status not in {"OK", "ABSTAIN"}:
        # A non-OK status without the upstream failure flag violates the R2
        # contract; fail closed rather than guessing a preserved outcome.
        raise AnchoredError(
            f"{case_id}: non-OK baseline status {baseline_status!r} without "
            "an upstream failure entry"
        )

    case = entry["case"]
    selected = list(case_selection(entry))
    if baseline_status == "ABSTAIN":
        # This candidate does not attempt to recover missing translations.
        return {
            "case_id": case_id,
            "input": R._input_evidence(row),
            "source_selection": row["source_selection"],
            "upstream_failure": False,
            "baseline_status": "ABSTAIN",
            "candidate_status": "ABSTAIN",
            "baseline_extraction": baseline_extraction,
            "candidate_extraction": dict(baseline_extraction),
            "baseline_primary_translation": None,
            "candidate_primary_translation": None,
            "baseline_target_span": None,
            "candidate_target_span": None,
            "selected_source_indices": selected,
            "baseline_word_pairs": baseline_pairs,
            "candidate_word_pairs": baseline_pairs,
            "proposed_edges": [],
            "admitted_edges": [],
            "rejected_proposals": [],
            "anchor_target_tokens": [],
            "anchored_component": [],
            "component_diagnostics": None,
            "recovery_audit": [],
            "added_edges": [],
            "changed_status": False,
            "changed_primary": False,
            "candidate_attempted": False,
        }

    # Baseline OK: propose, constrain, admit, extract.
    proposed, audit = propose_edges(
        {
            "sim": entry["sim"],
            "source_tokens": case["source_tokens"],
            "target_tokens": case["target_tokens"],
            "source_map": case["source_map"],
            "target_map": case["target_map"],
        },
        baseline_pairs,
    )
    decision = anchored_candidate(
        case["target_tokens"], baseline_extraction, selected, proposed
    )
    merged = candidate_pairs(baseline_pairs, decision["admitted_edges"])
    candidate_extraction = A.extract(
        case["mt_text"],
        case["target_tokens"],
        merged,
        len(case["source_tokens"]),
        selected,
    )
    if candidate_extraction["status"] != "OK":
        raise InvariantViolation(
            f"{case_id}: OK baseline became {candidate_extraction['status']} "
            f"({candidate_extraction.get('abstention_reason')}); "
            "anchored extension must not create gaps or empty spans"
        )
    _require(
        candidate_extraction["target_span"] is not None,
        f"{case_id}: OK candidate has no target span",
    )
    baseline_primary = baseline_extraction["primary_translation"]
    candidate_primary = candidate_extraction["primary_translation"]
    return {
        "case_id": case_id,
        "input": R._input_evidence(row),
        "source_selection": row["source_selection"],
        "upstream_failure": False,
        "baseline_status": "OK",
        "candidate_status": "OK",
        "baseline_extraction": baseline_extraction,
        "candidate_extraction": candidate_extraction,
        "baseline_primary_translation": baseline_primary,
        "candidate_primary_translation": candidate_primary,
        "baseline_target_span": baseline_extraction["target_span"],
        "candidate_target_span": candidate_extraction["target_span"],
        "selected_source_indices": selected,
        "baseline_word_pairs": baseline_pairs,
        "candidate_word_pairs": merged,
        "proposed_edges": proposed,
        "eligible_edges": decision["eligible_edges"],
        "admitted_edges": decision["admitted_edges"],
        "rejected_proposals": decision["rejected_proposals"],
        "anchor_target_tokens": decision["anchor_target_tokens"],
        "anchored_component": decision["anchored_component"],
        "component_diagnostics": decision["component_diagnostics"],
        "recovery_audit": audit,
        "added_edges": decision["admitted_edges"],
        "changed_status": False,
        "changed_primary": baseline_primary != candidate_primary,
        "candidate_attempted": True,
    }


def case_selection(entry: Mapping[str, Any]) -> Sequence[int]:
    """Selected source indices when recorded; empty for a failed R2 row.

    The accepted R2 failure contract does not require ``selected_source_indices``
    in the alignment block, so a missing block or key yields an empty list rather
    than a KeyError. Successful rows still require the frozen value.
    """
    case = entry.get("case")
    if case is not None and "selected_source_indices" in case:
        return case["selected_source_indices"]
    alignment = entry["row"].get("alignment") or {}
    selected = alignment.get("selected_source_indices")
    if selected is None:
        _require(
            entry.get("upstream_failure") is True,
            f"{entry['row']['case_id']}: success row has no selected source indices",
        )
        return []
    return selected


# ---------------------------------------------------------------------------
# Replay driver over the sealed Stage D baseline
# ---------------------------------------------------------------------------


def require_output_free(path: Path, private: Path | None = None) -> Path:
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


def replay(
    records_path: Path,
    tensor_dir: Path,
    output_dir: Path,
    *,
    private: Path | None = None,
) -> dict[str, Any]:
    """Validate the complete sealed baseline, then run the anchored candidate."""
    private = PRIVATE if private is None else private
    require_output_free(output_dir, private)
    try:
        entries, unsealed_extras = R.load_baseline(records_path, tensor_dir)
    except R.ReplayError as error:
        raise AnchoredError(f"baseline rejected: {error}") from error
    _require(
        len(entries) == EXPECTED_CASES,
        f"baseline validation produced {len(entries)} rows",
    )

    rows: list[dict[str, Any]] = []
    for entry in entries:
        rows.append(run_case(entry))
    _require(
        [row["case_id"] for row in rows]
        == [f"{CASE_ID_PREFIX}{index:04d}" for index in range(1, EXPECTED_CASES + 1)],
        "paired evidence is not in the frozen input order",
    )

    attempted = [row for row in rows if row["candidate_attempted"]]
    failures = [row for row in rows if row["upstream_failure"]]
    failure_reasons: dict[str, int] = {}
    for row in failures:
        failure_reasons[row["baseline_reason"]] = (
            failure_reasons.get(row["baseline_reason"], 0) + 1
        )
    baseline_ok = [row for row in rows if row["baseline_status"] == "OK"]
    counts = {
        "rows": len(rows),
        "success_rows": len(rows) - len(failures),
        "upstream_failures": len(failures),
        "upstream_failure_reasons": dict(sorted(failure_reasons.items())),
        "upstream_failures_with_tensor": sum(
            row["partial_tensor_evidence"] is not None for row in failures
        ),
        "upstream_failures_without_tensor": sum(
            row["partial_tensor_evidence"] is None for row in failures
        ),
        "upstream_failures_without_selection": sum(
            not row["selected_source_indices"] for row in failures
        ),
        "baseline_ok": sum(row["baseline_status"] == "OK" for row in rows),
        "baseline_abstain": sum(row["baseline_status"] == "ABSTAIN" for row in rows),
        "baseline_error": sum(row["baseline_status"] == "ERROR" for row in rows),
        "candidate_ok": sum(row["candidate_status"] == "OK" for row in rows),
        "candidate_abstain": sum(row["candidate_status"] == "ABSTAIN" for row in rows),
        "candidate_error": sum(row["candidate_status"] == "ERROR" for row in rows),
        "candidate_attempted": len(attempted),
        "changed_status": sum(row["changed_status"] for row in rows),
        "changed_primary": sum(row["changed_primary"] for row in rows),
        "rows_with_proposals": sum(bool(row["proposed_edges"]) for row in rows),
        "rows_with_admitted": sum(bool(row["admitted_edges"]) for row in rows),
        "proposed_edges": sum(len(row["proposed_edges"]) for row in rows),
        "eligible_edges": sum(len(row.get("eligible_edges", [])) for row in rows),
        "admitted_edges": sum(len(row["admitted_edges"]) for row in rows),
        "rejected_unselected_source": sum(
            proposal["reason"] == REASON_UNSELECTED_SOURCE
            for row in rows
            for proposal in row["rejected_proposals"]
        ),
        "rejected_outside_component": sum(
            proposal["reason"] == REASON_OUTSIDE_COMPONENT
            for row in rows
            for proposal in row["rejected_proposals"]
        ),
        "extended_left": sum(
            bool(row["component_diagnostics"] and row["component_diagnostics"]["extended_left"])
            for row in attempted
        ),
        "extended_right": sum(
            bool(row["component_diagnostics"] and row["component_diagnostics"]["extended_right"])
            for row in attempted
        ),
        "new_technical_abstentions": 0,
    }
    _require(
        counts["baseline_ok"] == len(baseline_ok),
        "baseline OK accounting is inconsistent",
    )
    _require(
        counts["success_rows"] + counts["upstream_failures"] == counts["rows"],
        "paired row accounting is incomplete",
    )
    _require(
        counts["candidate_ok"] + counts["candidate_abstain"] + counts["candidate_error"]
        == counts["rows"],
        "candidate accounting is incomplete",
    )
    _require(
        counts["candidate_error"] == counts["baseline_error"],
        "a failed baseline row changed its status",
    )
    _require(
        all(row["proposed_edges"] == [] and row["admitted_edges"] == [] for row in failures),
        "a failed row carried anchored proposals",
    )
    _require(
        all(
            not row["candidate_attempted"]
            and row["baseline_extraction"] == row["candidate_extraction"]
            for row in failures
        ),
        "a failed row was re-attempted or altered",
    )
    _require(
        counts["candidate_abstain"] <= counts["baseline_abstain"]
        and counts["candidate_error"] <= counts["baseline_error"],
        "candidate created a new technical abstention",
    )

    records = b"".join(A.canonical_json(row) + b"\n" for row in rows)
    output_dir.mkdir(mode=0o700)
    try:
        (output_dir / "paired-records.jsonl").write_bytes(records)
        manifest = {
            "schema": SCHEMA,
            "task": TASK,
            "stage": "anchored-replay",
            "algorithm": {
                "baseline": "Mutual ArgMax + U-LONGEST",
                "candidate": "anchored target-span extension",
                "proposals": "recover_unowned_targets (immutable)",
                "constraint": "selected-source endpoint + maximal consecutive "
                "lexical component containing the baseline anchor",
                "original_edges_preserved": True,
                "gap_filling": False,
                "ownership_reassignment": False,
                "fallback": False,
            },
            "inputs": EXPECTED_CASES,
            "rows": len(rows),
            "input_sha256": INPUT_SHA256,
            "baseline": {
                "records_sha256": R.sha256_file(records_path.resolve()),
                "sha256sums_sha256": R.sha256_file(
                    records_path.resolve().parent / "SHA256SUMS"
                ),
                "complete": True,
                "validated_rows": len(entries),
                "success_rows": counts["success_rows"],
                "upstream_failures": counts["upstream_failures"],
                "upstream_failure_reasons": counts["upstream_failure_reasons"],
                "unsealed_extras": sorted(unsealed_extras),
            },
            "counts": counts,
            "evidence": {
                "paired_records_sha256": hashlib.sha256(records).hexdigest(),
                "rows": len(rows),
                "text_bearing": True,
                "privacy": "private artifact only; never publish this file",
            },
            "inference": {
                "bergamot_calls": 0,
                "onnx_sessions": 0,
                "models_loaded": 0,
                "source": "saved baseline vectors only",
            },
        }
        (output_dir / "paired-summary.json").write_text(
            json.dumps(manifest, indent=2, ensure_ascii=False) + "\n",
            encoding="utf-8",
        )
        with (output_dir / "SHA256SUMS").open("x", encoding="utf-8") as stream:
            for name in ("paired-records.jsonl", "paired-summary.json"):
                stream.write(f"{R.sha256_file(output_dir / name)}  {name}\n")
    except BaseException:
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
    except AnchoredError as error:
        print(f"anchored replay refused: {error}", file=sys.stderr)
        return 1
    print(json.dumps(manifest["counts"], ensure_ascii=False))
    return 0


if __name__ == "__main__":
    sys.exit(main())
