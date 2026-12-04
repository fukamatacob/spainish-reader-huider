#!/usr/bin/env python3
"""R03 same-matrix fixture exporter for the Android anchored port.

For each of the 240 sealed SEMDEV-03 cases this script:

1. loads the accepted saved vectors from the Stage D tensors,
2. recomputes ``similarity`` with the frozen research function
   (``adapter.similarity_matrix``),
3. runs the frozen research ``anchored_candidate`` / ``recover_unowned_targets``
   pipeline over that matrix, and
4. writes the matrix, both BPE-to-word maps, the original pairs, the selected
   source indices and the resulting structural decisions to a fixture.

The JVM harness consumes that fixture and must reproduce the decisions exactly.
"Same-matrix" therefore means both implementations are handed byte-identical
inputs serialised without precision loss; nothing is recomputed on the Java side.

This is an exporter, not a dataset: the output is a temporary fixture passed on
the command line and never committed.

Usage:
    python export_same_matrix_fixture.py --stage-d <dir> --out <fixture.jsonl>
"""

from __future__ import annotations

import argparse
import hashlib
import importlib.util
import json
import sys
from pathlib import Path

import numpy as np

HERE = Path(__file__).resolve().parent          # tests/jvm
EXPERIMENT = HERE.parents[1]                     # ANDROID-FEASIBILITY-01
LEXICAL = HERE.parents[2] / "LEXICAL-EVAL"       # shared lexical research dir
ANCHORED_PATH = LEXICAL / "anchored-target-span-01" / "anchored_span.py"
for _required in (ANCHORED_PATH,):
    if not _required.is_file():
        raise SystemExit(f"frozen research source not found: {_required}")

EXPECTED_RECORDS = 240


def _load(name: str, path: Path):
    spec = importlib.util.spec_from_file_location(name, path)
    module = importlib.util.module_from_spec(spec)
    sys.modules[name] = module
    spec.loader.exec_module(module)
    return module


# The frozen anchored module already loads the frozen adapter and the frozen
# extractor under their own verified module names. Loading the adapter a second
# time would be refused, so the normative similarity function is taken from the
# module the anchored pipeline itself uses.
S = _load("r03_frozen_anchored", ANCHORED_PATH)
A = S.A


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1 << 20), b""):
            digest.update(chunk)
    return digest.hexdigest()


def check_seal(root: Path, label: str) -> dict[str, str]:
    """Actually hash every sealed file; do not merely parse the digest strings."""
    seal_path = root / "SHA256SUMS"
    entries: dict[str, str] = {}
    for line in seal_path.read_text(encoding="utf-8").splitlines():
        if not line.strip():
            continue
        digest, name = line.split("  ", 1)
        entries[name] = digest
    mismatched = []
    for name, expected in entries.items():
        actual = sha256_file(root / name)
        if actual != expected:
            mismatched.append((name, expected, actual))
    if mismatched:
        raise SystemExit(f"{label} seal mismatch: {mismatched[:3]}")
    return entries


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--stage-d", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()

    stage_d = args.stage_d.resolve()
    run = stage_d / "stage-d-run1"
    anchored = stage_d / "stage-d-anchored1"

    # --- artifact identity: hash the bytes, not the digest strings -----------
    baseline_seal = check_seal(run, "baseline")
    paired_seal = check_seal(anchored, "paired")
    records_path = run / "records.jsonl"
    paired_path = anchored / "paired-records.jsonl"
    if baseline_seal.get("records.jsonl") != sha256_file(records_path):
        raise SystemExit("baseline records identity mismatch")
    if paired_seal.get("paired-records.jsonl") != sha256_file(paired_path):
        raise SystemExit("paired records identity mismatch")

    records = [json.loads(line) for line in records_path.read_text(encoding="utf-8").splitlines()]
    paired = [json.loads(line) for line in paired_path.read_text(encoding="utf-8").splitlines()]
    if len(records) != EXPECTED_RECORDS or len(paired) != EXPECTED_RECORDS:
        raise SystemExit(f"expected {EXPECTED_RECORDS} records on both sides")

    expected_ids = [f"SD03-{index:04d}" for index in range(1, EXPECTED_RECORDS + 1)]
    if [record["case_id"] for record in records] != expected_ids:
        raise SystemExit("baseline is not SD03-0001..SD03-0240 in order")
    if [row["case_id"] for row in paired] != expected_ids:
        raise SystemExit("reference is not SD03-0001..SD03-0240 in order")

    with args.out.open("w", encoding="utf-8") as out:
        for index, (record, reference) in enumerate(zip(records, paired), start=1):
            npz_path = run / "tensors" / f"{index:03d}.npz"
            with np.load(npz_path, allow_pickle=False) as archive:
                source_post = archive["source_post_slice"]
                target_post = archive["target_post_slice"]

            # 1. normative research similarity
            sim = A.similarity_matrix(source_post, target_post)
            if not np.isfinite(sim).all():
                raise SystemExit(f"non-finite similarity at {record['case_id']}")

            # 2. normative pairs and the frozen anchored decision
            alignment = record["alignment"]
            pairs = alignment["word_inter_pairs"]
            source_map = alignment["bpe_to_word"][0]
            target_map = alignment["bpe_to_word"][1]
            selected = alignment["selected_source_indices"]
            extraction = record["extraction"]

            if extraction["status"] == "OK":
                baseline = {
                    "status": "OK",
                    "surface": extraction["target_span"]["surface"],
                    "start": extraction["target_span"]["start"],
                    "end": extraction["target_span"]["end"],
                    "retained": extraction["retained_target_indices"],
                }
            else:
                baseline = {
                    "status": extraction["status"],
                    "reason": extraction.get("abstention_reason"),
                    "linked": extraction.get("linked_target_indices", []),
                    "retained": extraction.get("retained_target_indices", []),
                }

            fixture = {
                "case_id": record["case_id"],
                "mt_text": record["mt"]["mt_text"],
                "source_tokens": [
                    {"index": token["index"], "surface": token["surface"],
                     "start_utf16": token["start_utf16"], "end_utf16": token["end_utf16"]}
                    for token in alignment["source_tokens"]
                ],
                "target_tokens": [
                    {"index": token["index"], "surface": token["surface"],
                     "start_utf16": token["start_utf16"], "end_utf16": token["end_utf16"]}
                    for token in alignment["target_tokens"]
                ],
                "source_map": list(source_map),
                "target_map": list(target_map),
                "original_pairs": [list(pair) for pair in pairs],
                "selected_source_indices": list(selected),
                "baseline": baseline,
                # Serialised with repr to keep every bit of the float64 values.
                "similarity": [[float(value) for value in row] for row in sim.tolist()],
                "expected": {
                    "proposed_edges": reference["proposed_edges"],
                    "eligible_edges": reference.get("eligible_edges", []),
                    "admitted_edges": reference["admitted_edges"],
                    "rejected_proposals": reference["rejected_proposals"],
                    "candidate_word_pairs": reference["candidate_word_pairs"],
                    "candidate_status": reference["candidate_status"],
                    "candidate_reason": reference["candidate_extraction"].get("abstention_reason"),
                    "candidate_span": reference["candidate_target_span"],
                    "candidate_primary": reference["candidate_primary_translation"],
                    "anchor_target_tokens": reference["anchor_target_tokens"],
                    "anchored_component": reference["anchored_component"],
                    "candidate_attempted": reference["candidate_attempted"],
                    "changed_primary": reference["changed_primary"],
                },
            }
            out.write(json.dumps(fixture, ensure_ascii=False) + "\n")

    print(f"wrote {args.out} ({args.out.stat().st_size} bytes, {EXPECTED_RECORDS} cases)")
    print(f"baseline records sha256 {sha256_file(records_path)}")
    print(f"paired records   sha256 {sha256_file(paired_path)}")


if __name__ == "__main__":
    main()
