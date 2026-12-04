#!/usr/bin/env python3
"""Stage D candidate replay over saved SEMDEV-02 baseline evidence.

This module never calls Bergamot, ONNX or any model. It consumes the baseline
records produced by run_semdev.py, validates that the baseline is complete for
all 240 inputs, then applies the fixed Recovery adapter to the saved vectors and
extracts candidate spans with the unchanged extractor.

Failure contract:
- an upstream failure row stays a failure row in both configurations;
- no candidate work happens before the complete baseline is validated;
- an existing output directory is rejected, never overwritten.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import sys
from pathlib import Path
from typing import Any, Iterable, Mapping, Sequence

import numpy as np

import adapter as A

EXPECTED_CASES = 240
CASE_ID_PREFIX = "SD02-"
INPUT_SHA256 = "67ef077b8ba3c2ad0b6ff797a24e0391cc01935d7e86a65a25d4337896b60fca"
SCHEMA = "recovery-independent-dev-paired-v1"


class ReplayError(ValueError):
    """The paired evidence could not be produced without violating the contract."""


def _require(condition: Any, message: str) -> None:
    if not condition:
        raise ReplayError(message)


def sha256_file(path: Path) -> str:
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def load_baseline(records_path: Path, tensor_root: Path) -> list[dict[str, Any]]:
    """Load and identity-check the baseline records produced by run_semdev.py."""
    _require(records_path.is_file(), f"baseline records missing at {records_path}")
    rows = [
        json.loads(line)
        for line in records_path.read_text(encoding="utf-8").splitlines()
        if line.strip()
    ]
    _require(
        len(rows) == EXPECTED_CASES,
        f"baseline has {len(rows)} records, expected {EXPECTED_CASES}",
    )
    ids = [row.get("case_id") for row in rows]
    _require(len(set(ids)) == len(ids), "duplicate baseline case IDs")
    for index, row in enumerate(rows, start=1):
        _require(
            row["case_id"] == f"{CASE_ID_PREFIX}{index:04d}",
            f"case ID {row['case_id']} is out of sequence at row {index}",
        )
    aggregate = A.input_aggregate_sha256(rows)
    _require(
        aggregate == INPUT_SHA256,
        f"baseline input aggregate {aggregate} != {INPUT_SHA256}",
    )
    _require(tensor_root.is_dir(), f"tensor directory missing at {tensor_root}")
    paths = []
    for row in rows:
        tensors = row.get("alignment", {}).get("tensors") or {}
        if tensors:
            paths.append(tensor_root / Path(tensors["path"]).name)
    _require(len(paths) >= EXPECTED_CASES, "incomplete baseline tensor inventory")
    return rows


def baseline_is_complete(rows: Sequence[Mapping[str, Any]]) -> tuple[bool, list[str]]:
    """Every input must be accounted for, including explicit upstream failures."""
    problems: list[str] = []
    if len(rows) != EXPECTED_CASES:
        problems.append(f"record count {len(rows)} != {EXPECTED_CASES}")
    for row in rows:
        extraction = row.get("extraction")
        if not isinstance(extraction, Mapping):
            problems.append(f"{row.get('case_id')}: extraction missing")
            continue
        status = extraction.get("status")
        if status not in {"OK", "ABSTAIN", "ERROR"}:
            problems.append(f"{row.get('case_id')}: unexpected status {status!r}")
    return (not problems), problems


def require_output_free(path: Path) -> Path:
    """Reject any existing output path; never overwrite prior evidence."""
    _require(not path.exists(), f"output already exists: {path}")
    return path


def process_case(row: Mapping[str, Any], tensor_dir: Path) -> dict[str, Any]:
    """Produce one paired row. Candidate work runs only on saved vectors."""
    case_id = row["case_id"]
    extraction = row["extraction"]
    status = extraction.get("status")
    if status == "ERROR":
        # Upstream failures stay failures in both configurations and remain in
        # the denominator; no candidate is attempted.
        return {
            "case_id": case_id,
            "configuration": "paired",
            "upstream_failure": True,
            "baseline_status": "ERROR",
            "candidate_status": "ERROR",
            "changed_status": False,
            "changed_primary": False,
            "added_edges": [],
            "recovery_audit": [],
            "note": "upstream failure preserved in both configurations",
        }

    tensors = row["alignment"]["tensors"]
    path = Path(tensors["path"])
    if not path.is_absolute():
        path = tensor_dir / path.name
    _require(path.is_file(), f"{case_id}: tensor file missing at {path}")
    _require(sha256_file(path) == tensors["sha256"], f"{case_id}: tensor hash mismatch")
    with np.load(path, allow_pickle=False) as loaded:
        arrays = {name: loaded[name] for name in A.ALL_ARRAYS}
    case = A.validate_record(row, arrays)

    sim = A.similarity_matrix(case["source_post"], case["target_post"])
    baseline_pairs, _ = A.mutual_argmax(
        sim, case["source_map"], case["target_map"], len(case["source_tokens"]), len(case["target_tokens"])
    )
    _require(
        baseline_pairs == case["word_inter_pairs"],
        f"{case_id}: baseline pairs do not replay from saved vectors",
    )
    baseline = A.extract(
        case["mt_text"],
        case["target_tokens"],
        baseline_pairs,
        len(case["source_tokens"]),
        case["selected_source_indices"],
    )
    recorded = case["recorded_extraction"]
    _require(
        (baseline["status"], baseline["primary_translation"], baseline["abstention_reason"])
        == (recorded["status"], recorded["primary_translation"], recorded["abstention_reason"]),
        f"{case_id}: baseline extraction differs from the saved record",
    )

    added, audit = A.recover_unowned_targets(
        sim,
        case["source_tokens"],
        case["target_tokens"],
        case["source_map"],
        case["target_map"],
        baseline_pairs,
    )
    candidate_pairs = A.candidate_pairs(baseline_pairs, added)
    candidate = A.extract(
        case["mt_text"],
        case["target_tokens"],
        candidate_pairs,
        len(case["source_tokens"]),
        case["selected_source_indices"],
    )
    return {
        "case_id": case_id,
        "configuration": "paired",
        "upstream_failure": False,
        "selected_source_indices": list(case["selected_source_indices"]),
        "original_pairs_count": len(baseline_pairs),
        "original_pairs_sha256": A.pair_digest(baseline_pairs),
        "candidate_pairs_sha256": A.pair_digest(candidate_pairs),
        "added_edges": added,
        "added_edges_relevant_to_selection": [
            pair for pair in added if pair[0] in case["selected_source_indices"]
        ],
        "recovery_audit": audit,
        "baseline_status": baseline["status"],
        "baseline_primary_sha256": (
            hashlib.sha256(baseline["primary_translation"].encode("utf-8")).hexdigest()
            if baseline["primary_translation"]
            else None
        ),
        "candidate_status": candidate["status"],
        "candidate_primary_sha256": (
            hashlib.sha256(candidate["primary_translation"].encode("utf-8")).hexdigest()
            if candidate["primary_translation"]
            else None
        ),
        "changed_status": baseline["status"] != candidate["status"],
        "changed_primary": (
            baseline["primary_translation"] != candidate["primary_translation"]
        ),
    }


def replay(
    records_path: Path,
    tensor_dir: Path,
    output_dir: Path,
    *,
    limit: int | None = None,
    provider: Any = None,
) -> dict[str, Any]:
    """Run the paired replay with a strict baseline-first gate.

    ``provider`` exists only for synthetic tests: it must never be used in a real
    run, and its presence is recorded in the manifest.
    """
    if provider is not None:
        raise ReplayError("candidate replay accepts no provider; it must stay model-free")
    rows = load_baseline(records_path, tensor_dir)
    complete, problems = baseline_is_complete(rows)
    _require(
        complete,
        "baseline is not complete for all inputs; candidate replay refused: "
        + "; ".join(problems[:5]),
    )
    require_output_free(output_dir)
    output_dir.mkdir(mode=0o700)

    selected = rows if limit is None else rows[:limit]
    paired = []
    for row in selected:
        paired.append(process_case(row, tensor_dir))

    counts = {
        "rows": len(paired),
        "upstream_failures": sum(row["upstream_failure"] for row in paired),
        "changed_status": sum(row["changed_status"] for row in paired),
        "changed_primary": sum(row["changed_primary"] for row in paired),
        "added_edges": sum(len(row["added_edges"]) for row in paired),
    }
    manifest = {
        "schema": SCHEMA,
        "task": "RECOVERY-INDEPENDENT-DEV-01",
        "stage": "candidate-replay",
        "inputs": EXPECTED_CASES,
        "rows": len(paired),
        "input_sha256": INPUT_SHA256,
        "records_sha256": sha256_file(records_path),
        "baseline_complete": True,
        "counts": counts,
        "inference": {
            "bergamot_calls": 0,
            "onnx_sessions": 0,
            "models_loaded": 0,
            "source": "saved baseline vectors only",
        },
        "provider_injected": provider is not None,
    }
    (output_dir / "paired-records.jsonl").write_bytes(
        b"".join(
            json.dumps(row, ensure_ascii=False, sort_keys=True, allow_nan=False).encode("utf-8")
            + b"\n"
            for row in paired
        )
    )
    (output_dir / "paired-summary.json").write_text(
        json.dumps(manifest, indent=2, ensure_ascii=False) + "\n", encoding="utf-8"
    )
    with (output_dir / "SHA256SUMS").open("x", encoding="utf-8") as stream:
        for name in ("paired-records.jsonl", "paired-summary.json"):
            stream.write(f"{sha256_file(output_dir / name)}  {name}\n")
    return manifest


def main(argv: Sequence[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--records", type=Path, required=True)
    parser.add_argument("--tensors", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args(argv)
    manifest = replay(args.records, args.tensors, args.output)
    print(json.dumps(manifest["counts"], ensure_ascii=False))
    return 0


if __name__ == "__main__":
    sys.exit(main())
