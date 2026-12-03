#!/usr/bin/env python3
"""Deterministic saved-vector replay for SEMDEV-UNOWNED-TARGET-RECOVERY-01.

Reads the frozen #104 records and NPZ tensors from the private technical-evidence
archive, validates every identity, reproduces the original mutual ArgMax baseline
for all 120 cases, then runs the single fixed candidate. No model, no ONNX, no
new inference, no reference/oracle input.

Outputs are text-free: case IDs, numeric token indices, statuses, reasons, hashes
and metrics only. Sentence and MT strings never leave the private archive.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import platform
import sys
from pathlib import Path
from typing import Any

import numpy as np

import adapter as A

HERE = Path(__file__).resolve().parent
DEFAULT_EVIDENCE_ROOT = Path(
    "/Users/gregorymatasov/Downloads/HBE-300-run/private-evidence/"
    "ARGMAX-SEMDEV-BASELINE-01"
)
DEFAULT_RUN = DEFAULT_EVIDENCE_ROOT / "stage-b-run1"


def sha256_file(path: Path) -> str:
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def read_rows(path: Path) -> list[dict[str, Any]]:
    rows = [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines() if line]
    A._require(len(rows) == A.CASE_COUNT, f"{path.name}: expected {A.CASE_COUNT} rows")
    return rows


def load_arrays(record: dict[str, Any], run_dir: Path) -> dict[str, np.ndarray]:
    tensors = record["alignment"]["tensors"]
    path = Path(tensors["path"])
    if not path.is_absolute():
        path = run_dir / path
    A._require(path.is_file(), f"{record['case_id']}: tensor file {path} missing")
    A._require(
        sha256_file(path) == tensors["sha256"],
        f"{record['case_id']}: tensor file hash mismatch",
    )
    with np.load(path, allow_pickle=False) as loaded:
        return {name: loaded[name] for name in A.ALL_ARRAYS}


def span_record(extraction: dict[str, Any]) -> dict[str, Any]:
    span = extraction["target_span"]
    return {
        "status": extraction["status"],
        "abstention_reason": extraction["abstention_reason"],
        "linked_target_indices": extraction["linked_target_indices"],
        "retained_target_indices": extraction["retained_target_indices"],
        "trimmed_leading_punctuation_indices": extraction[
            "trimmed_leading_punctuation_indices"
        ],
        "trimmed_trailing_punctuation_indices": extraction[
            "trimmed_trailing_punctuation_indices"
        ],
        "span_start_utf16": span["start"] if span else None,
        "span_end_utf16": span["end"] if span else None,
        "primary_sha256": (
            hashlib.sha256(span["surface"].encode("utf-8")).hexdigest() if span else None
        ),
        "primary_token_count": (
            len(extraction["retained_target_indices"]) if span else 0
        ),
    }


def span_record_full(extraction: dict[str, Any]) -> dict[str, Any]:
    """Local-only projection that keeps the designated primary translation."""
    record = span_record(extraction)
    span = extraction["target_span"]
    record["primary_translation"] = span["surface"] if span else None
    return record


def run(
    evidence_root: Path, run_dir: Path, out_dir: Path, local_dir: Path | None = None
) -> dict[str, Any]:
    records_path = run_dir / "records.jsonl"
    A._require(records_path.is_file(), f"{records_path} is missing")
    A._require(
        sha256_file(records_path) == A.RECORDS_SHA256,
        "records.jsonl does not match the frozen #104 hash",
    )
    records = read_rows(records_path)
    A._require(len(A.case_ids(records)) == A.CASE_COUNT, "case IDs are not unique")
    A._require(
        A.input_aggregate_sha256(records) == A.INPUT_SHA256,
        "input aggregate hash mismatch",
    )

    baseline_rows: list[dict[str, Any]] = []
    candidate_rows: list[dict[str, Any]] = []
    local_rows: list[dict[str, Any]] = []
    invalid: list[dict[str, Any]] = []
    totals = {
        "cases": 0,
        "baseline_ok": 0,
        "baseline_abstain": 0,
        "candidate_ok": 0,
        "candidate_abstain": 0,
        "candidate_error": 0,
        "changed_status": 0,
        "changed_primary": 0,
        "added_edges": 0,
        "cases_with_added_edges": 0,
        "recovered_targets": 0,
        "rejected_targets": 0,
        "reject_reasons": {},
        "original_pairs_total": 0,
    }

    for record in records:
        arrays = load_arrays(record, run_dir)
        try:
            case = A.validate_record(record, arrays)
        except A.EvidenceError as error:
            invalid.append({"case_id": record.get("case_id"), "error": str(error)})
            continue

        sim = A.similarity_matrix(case["source_post"], case["target_post"])
        baseline_pairs, baseline_links = A.mutual_argmax(
            sim, case["source_map"], case["target_map"]
        )
        A._require(
            baseline_pairs == case["word_inter_pairs"],
            f"{case['case_id']}: replayed word pairs differ from the frozen baseline",
        )
        A._require(
            baseline_links == case["bpe_inter_pairs"],
            f"{case['case_id']}: replayed BPE links differ from the frozen baseline",
        )

        baseline = A.extract(
            case["mt_text"],
            case["target_tokens"],
            baseline_pairs,
            len(case["source_tokens"]),
            case["selected_source_indices"],
        )
        expected = case["recorded_extraction"]
        A._require(
            baseline["status"] == expected["status"]
            and baseline["primary_translation"] == expected["primary_translation"]
            and baseline["retained_target_indices"] == expected["retained_target_indices"]
            and baseline["linked_target_indices"] == expected["linked_target_indices"]
            and baseline["abstention_reason"] == expected["abstention_reason"],
            f"{case['case_id']}: baseline extraction does not reproduce the frozen record",
        )

        added, audit = A.recover_unowned_targets(
            sim,
            case["source_tokens"],
            case["target_tokens"],
            case["source_map"],
            case["target_map"],
            baseline_pairs,
        )
        repeat_added, repeat_audit = A.recover_unowned_targets(
            sim,
            case["source_tokens"],
            case["target_tokens"],
            case["source_map"],
            case["target_map"],
            baseline_pairs,
        )
        A._require(
            added == repeat_added and audit == repeat_audit,
            f"{case['case_id']}: recovery is not deterministic",
        )

        candidate = A.candidate_pairs(baseline_pairs, added)
        A._require(
            all(list(pair) in candidate for pair in baseline_pairs),
            f"{case['case_id']}: an original pair was dropped",
        )
        A._require(
            len(candidate) == len(baseline_pairs) + len(added),
            f"{case['case_id']}: candidate added a duplicate pair",
        )
        owned_before = {target for _, target in baseline_pairs}
        added_targets = [target for _, target in added]
        A._require(
            len(set(added_targets)) == len(added_targets),
            f"{case['case_id']}: duplicate target in one pass",
        )
        for source, target in added:
            A._require(
                target not in owned_before,
                f"{case['case_id']}: an owned target was reassigned",
            )
            A._require(
                A.core.is_lexical(case["target_tokens"][target]["surface"]),
                f"{case['case_id']}: punctuation acquired an owner",
            )

        result = A.extract(
            case["mt_text"],
            case["target_tokens"],
            candidate,
            len(case["source_tokens"]),
            case["selected_source_indices"],
        )

        base_span = span_record(baseline)
        cand_span = span_record(result)
        changed_status = base_span["status"] != cand_span["status"]
        changed_primary = base_span["primary_sha256"] != cand_span["primary_sha256"]
        relevant_added = [
            pair for pair in added if pair[0] in case["selected_source_indices"]
        ]

        totals["cases"] += 1
        totals["baseline_ok"] += baseline["status"] == "OK"
        totals["baseline_abstain"] += baseline["status"] == "ABSTAIN"
        totals["candidate_ok"] += result["status"] == "OK"
        totals["candidate_abstain"] += result["status"] == "ABSTAIN"
        totals["candidate_error"] += result["status"] == "ERROR"
        totals["changed_status"] += changed_status
        totals["changed_primary"] += changed_primary
        totals["added_edges"] += len(added)
        totals["cases_with_added_edges"] += bool(added)
        totals["original_pairs_total"] += len(baseline_pairs)
        for entry in audit:
            if entry["status"] == "REJECTED":
                totals["rejected_targets"] += 1
                totals["reject_reasons"][entry["reason"]] = (
                    totals["reject_reasons"].get(entry["reason"], 0) + 1
                )
            else:
                totals["recovered_targets"] += 1

        row = {
            "case_id": case["case_id"],
            "input_record_sha256": record["input_record_sha256"],
            "selected_source_indices": list(case["selected_source_indices"]),
            "original_pairs_count": len(baseline_pairs),
            "original_pairs_sha256": A.pair_digest(baseline_pairs),
            "candidate_pairs_sha256": A.pair_digest(candidate),
            "added_edges": added,
            "added_edges_relevant_to_selection": relevant_added,
            "recovery_audit": audit,
            "baseline": base_span,
            "candidate": cand_span,
            "changed_status": changed_status,
            "changed_primary": changed_primary,
            "primary_translation_changed": changed_primary,
        }
        baseline_rows.append(
            {
                "case_id": case["case_id"],
                "input_record_sha256": record["input_record_sha256"],
                **base_span,
            }
        )
        candidate_rows.append(row)
        if local_dir is not None:
            local_rows.append(
                {
                    "case_id": case["case_id"],
                    "input_record_sha256": record["input_record_sha256"],
                    "selected_source_indices": list(case["selected_source_indices"]),
                    "added_edges": added,
                    "baseline": span_record_full(baseline),
                    "candidate": span_record_full(result),
                }
            )

    if invalid:
        raise A.EvidenceError(
            f"{len(invalid)} records failed validation; first: {invalid[0]}"
        )
    A._require(totals["cases"] == A.CASE_COUNT, "not all cases were replayed")

    changed = [row for row in candidate_rows if row["changed_status"] or row["changed_primary"]]
    summary = {
        "schema": "semdev-unowned-target-recovery-v1",
        "task": "SEMDEV-UNOWNED-TARGET-RECOVERY-01",
        "hypothesis": (
            "reverse cosine agreement recovers globally unowned lexical target "
            "words without reassigning existing links"
        ),
        "inference": {
            "new_mt": False,
            "onnx_sessions": 0,
            "model_loading": False,
            "inputs": "saved #104 records and NPZ vectors only",
        },
        "pins": {
            "records_sha256": A.RECORDS_SHA256,
            "input_aggregate_sha256": A.INPUT_SHA256,
            "extractor_sha256": A.EXTRACTOR_SHA256,
            "evidence_archive_sha256": (
                "f2364b7dcc0b62e9ba00c25cea515f70fcaff37c12748425bb0ac24db0e0fbd5"
            ),
        },
        "environment": {
            "python": platform.python_version(),
            "numpy": np.__version__,
            "platform": platform.platform(),
            "threads": os.environ.get("OMP_NUM_THREADS"),
        },
        "baseline": {
            "cases": totals["cases"],
            "reproduced": totals["cases"],
            "ok": totals["baseline_ok"],
            "abstain": totals["baseline_abstain"],
            "original_pairs_total": totals["original_pairs_total"],
        },
        "candidate": {
            "ok": totals["candidate_ok"],
            "abstain": totals["candidate_abstain"],
            "error": totals["candidate_error"],
            "added_edges": totals["added_edges"],
            "cases_with_added_edges": totals["cases_with_added_edges"],
            "eligible_unowned_lexical_targets": (
                totals["recovered_targets"] + totals["rejected_targets"]
            ),
            "recovered_targets": totals["recovered_targets"],
            "rejected_targets": totals["rejected_targets"],
            "reject_reasons": dict(sorted(totals["reject_reasons"].items())),
            "changed_status": totals["changed_status"],
            "changed_primary": totals["changed_primary"],
            "changed_cases": [row["case_id"] for row in changed],
        },
        "note": (
            "Candidate outcomes are technical extraction results only. Semantic "
            "adjudication, oracle comparison and acceptance belong to the "
            "independent TL review; this manifest does not claim a gain."
        ),
    }

    out_dir.mkdir(parents=True, exist_ok=True)
    (out_dir / "baseline-records.jsonl").write_bytes(
        b"".join(A.canonical_json(row) + b"\n" for row in baseline_rows)
    )
    (out_dir / "candidate-records.jsonl").write_bytes(
        b"".join(A.canonical_json(row) + b"\n" for row in candidate_rows)
    )
    if local_dir is not None:
        local_dir.mkdir(parents=True, exist_ok=True)
        (local_dir / "candidate-with-primary.jsonl").write_bytes(
            b"".join(A.canonical_json(row) + b"\n" for row in local_rows)
        )
    (out_dir / "summary.json").write_bytes(
        json.dumps(summary, ensure_ascii=False, sort_keys=True, indent=2).encode("utf-8")
        + b"\n"
    )
    summary["outputs"] = {
        "baseline_records_sha256": sha256_file(out_dir / "baseline-records.jsonl"),
        "candidate_records_sha256": sha256_file(out_dir / "candidate-records.jsonl"),
    }
    (out_dir / "summary.json").write_bytes(
        json.dumps(summary, ensure_ascii=False, sort_keys=True, indent=2).encode("utf-8")
        + b"\n"
    )
    return summary


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--evidence-root", type=Path, default=DEFAULT_EVIDENCE_ROOT)
    parser.add_argument("--run-dir", type=Path, default=None)
    parser.add_argument("--out-dir", type=Path, default=HERE / "evidence")
    parser.add_argument(
        "--local-dir",
        type=Path,
        default=None,
        help="optional ignored local directory for text-bearing primary translations",
    )
    args = parser.parse_args(argv)
    run_dir = args.run_dir or (args.evidence_root / "stage-b-run1")
    summary = run(args.evidence_root, run_dir, args.out_dir, args.local_dir)
    print(
        "BASELINE {baseline[reproduced]}/{baseline[cases]} OK {baseline[ok]} "
        "ABSTAIN {baseline[abstain]}".format(**summary)
    )
    print(
        "CANDIDATE OK {ok} ABSTAIN {abstain} ERROR {error} added_edges {added_edges} "
        "changed_status {changed_status} changed_primary {changed_primary}".format(
            **summary["candidate"]
        )
    )
    print("OUT " + str(args.out_dir))
    return 0


if __name__ == "__main__":
    sys.exit(main())
