#!/usr/bin/env python3
"""Validate the finalized 1,200 end-to-end records against frozen evidence."""

from __future__ import annotations

import argparse
import collections
import json
from pathlib import Path
from typing import Any

from e2e_core import (
    B_ARCHIVE_SHA256,
    BASE_DIR,
    E2EError,
    MWE_ARCHIVE_SHA256,
    METHODS,
    POLICIES,
    canonical_json,
    compare_parity,
    load_bergamot_reference,
    load_bundle,
    load_simalign_reference,
    read_jsonl,
    sha256_bytes,
    sha256_file,
)
from mwe_core import utf16_slice


def check_target(text: str, span: Any, label: str) -> None:
    if not isinstance(span, dict) or set(span) != {"surface", "start", "end"}:
        raise E2EError(f"{label}: target span shape")
    if (
        not isinstance(span["start"], int)
        or not isinstance(span["end"], int)
        or span["start"] < 0
        or span["end"] <= span["start"]
        or span["end"] > len(text.encode("utf-16-le")) // 2
    ):
        raise E2EError(f"{label}: target span range")
    if utf16_slice(text, span["start"], span["end"]) != span["surface"]:
        raise E2EError(f"{label}: target span slice")


def source_indices(raw: dict[str, Any], span: dict[str, Any]) -> list[int]:
    return [
        token["index"]
        for token in raw["source_tokens"]
        if token["start_utf16"] < span["end_utf16"] and token["end_utf16"] > span["start_utf16"]
    ]


def native_subwords(probe: dict[str, Any], start_byte: int, end_byte: int) -> list[int]:
    return [
        token["word"]
        for token in probe["source_tokens"]
        if token["begin"] < end_byte and token["end"] > start_byte
    ]


def b_reason(record: dict[str, Any]) -> str | None:
    if record["status"] != "ABSTAIN":
        return None
    method = record["alignment"]["method"]
    if method.startswith("bergamot"):
        return record.get("raw_output", {}).get("selection_error")
    return record.get("alignment", {}).get("abstention_reason")


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--final", type=Path, default=BASE_DIR / "local-artifacts/e2e/final-run1")
    parser.add_argument("--html-probes", type=Path, default=BASE_DIR / "local-artifacts/e2e/html-probes-run1")
    parser.add_argument("--out", type=Path, default=BASE_DIR / "validation-report.json")
    args = parser.parse_args()

    bundle = load_bundle()
    bergamot = load_bergamot_reference()
    simalign = load_simalign_reference()
    policy_summary = json.loads((BASE_DIR / "source-policy-summary.json").read_text(encoding="utf-8"))
    policy_rows = read_jsonl(BASE_DIR / "local-artifacts/source-policy-manifest.jsonl")
    if sha256_file(BASE_DIR / "local-artifacts/source-policy-manifest.jsonl") != policy_summary["manifest_sha256"]:
        raise E2EError("policy manifest hash")
    policy_by_key = {(row["case_id"], row["policy"]): row for row in policy_rows}
    projection = bundle["projection"]
    case_ids = [row["case_id"] for row in projection]
    input_case_hashes = {row["case_id"]: sha256_bytes(canonical_json(row)) for row in projection}
    final_manifest = json.loads((args.final / "final-manifest.json").read_text(encoding="utf-8"))
    probes = read_jsonl(args.html_probes / "html-probe-results.jsonl")
    probe_by_key = {
        (row["case_id"], row["selected_span"]["start_utf16"], row["selected_span"]["end_utf16"]): row
        for row in probes
    }
    if len(probes) != 23:
        raise E2EError("probe results count")
    repeat = json.loads((BASE_DIR / "local-artifacts/e2e/repeat-comparison.json").read_text(encoding="utf-8"))
    if repeat.get("status") != "IDENTICAL" or repeat.get("differences"):
        raise E2EError("repeat comparison")

    errors: list[str] = []
    origins = collections.Counter()
    statuses = collections.Counter()
    baseline_parity = {"attempted": 0, "matched": 0, "mismatched": 0}
    file_hashes = {}
    total = 0
    for method in METHODS:
        for policy in POLICIES:
            name = f"predictions-{method}-{policy}.jsonl"
            path = args.final / name
            rows = read_jsonl(path)
            if len(rows) != 100:
                errors.append(f"{name}: record count {len(rows)}")
            if [row.get("case_id") for row in rows] != case_ids:
                errors.append(f"{name}: case order/set")
            file_hashes[name] = sha256_file(path)
            if final_manifest.get("outputs", {}).get(name) != file_hashes[name]:
                errors.append(f"{name}: manifest hash")
            for row in rows:
                total += 1
                case_id = row["case_id"]
                label = f"{case_id}/{method}/{policy}"
                if row.get("schema_version") != "mwe-e2e-prediction-v1" or row.get("task") != "MWE-SOURCE-UNIT-02":
                    errors.append(f"{label}: schema/task")
                if row.get("method") != method or row.get("policy") != policy:
                    errors.append(f"{label}: method/policy labels")
                projection_row = bundle["projection_by_id"][case_id]
                policy_row = policy_by_key[(case_id, policy)]
                if row.get("tap") != projection_row["tap"]:
                    errors.append(f"{label}: tap")
                if row.get("selected_source_span") != policy_row["selected_span"]:
                    errors.append(f"{label}: selected span")
                if row.get("source_selection_status") != policy_row["selection_status"]:
                    errors.append(f"{label}: selection status")
                if row.get("sentence_sha256") != sha256_bytes(projection_row["sentence"].encode("utf-8")):
                    errors.append(f"{label}: sentence hash")
                mt_text = row.get("mt_text")
                if mt_text != bundle["mt_only"][case_id]["mt_text"]:
                    errors.append(f"{label}: MT text")
                if row.get("mt_sha256") != sha256_bytes(mt_text.encode("utf-8")):
                    errors.append(f"{label}: MT hash")
                selected = policy_row["selected_span"]
                if not (
                    selected["start_utf16"] <= projection_row["tap"]["start_utf16"]
                    and selected["end_utf16"] >= projection_row["tap"]["end_utf16"]
                ):
                    errors.append(f"{label}: tap containment")
                raw = bundle["raw_alignments"][case_id]
                if row.get("selected_source_token_indices") != source_indices(raw, selected):
                    errors.append(f"{label}: source token indices")
                if method == "native":
                    probe = bundle["raw_probe"][case_id]
                    start_byte = bergamot.utf16_to_utf8_offset(projection_row["sentence"], selected["start_utf16"])
                    end_byte = bergamot.utf16_to_utf8_offset(projection_row["sentence"], selected["end_utf16"])
                    if row.get("selected_native_subword_indices") != native_subwords(probe, start_byte, end_byte):
                        errors.append(f"{label}: native subword indices")
                elif row.get("selected_native_subword_indices") is not None:
                    errors.append(f"{label}: unexpected native indices")
                origin = row.get("evidence_origin")
                if origin not in {"REUSED_UNCHANGED_RESULT", "REEXTRACTED_FROM_FROZEN_ALIGNMENT", "NEW_HTML_PROJECTION"}:
                    errors.append(f"{label}: origin {origin}")
                if policy_row["selected_is_tap"]:
                    if origin != "REUSED_UNCHANGED_RESULT":
                        errors.append(f"{label}: unchanged origin")
                elif method == "html":
                    if origin != "NEW_HTML_PROJECTION":
                        errors.append(f"{label}: html changed origin")
                elif origin != "REEXTRACTED_FROM_FROZEN_ALIGNMENT":
                    errors.append(f"{label}: changed origin")
                origins[origin] += 1
                statuses[f"{method}-{policy}-{row.get('status')}"] += 1
                evidence = row.get("evidence_hashes", {})
                if evidence.get("b_archive_sha256") != B_ARCHIVE_SHA256 or evidence.get("mwe_archive_sha256") != MWE_ARCHIVE_SHA256:
                    errors.append(f"{label}: archive hashes")
                if evidence.get("policy_manifest_sha256") != policy_summary["manifest_sha256"]:
                    errors.append(f"{label}: policy hash")
                if evidence.get("input_case_sha256") != input_case_hashes[case_id]:
                    errors.append(f"{label}: input case hash")
                if row.get("status") == "OK":
                    if row.get("target_en_span") is None or row.get("primary_translation") is None:
                        errors.append(f"{label}: OK null")
                    else:
                        check_target(mt_text, row["target_en_span"], label)
                        if row["primary_translation"] != row["target_en_span"]["surface"]:
                            errors.append(f"{label}: primary != target surface")
                    if row.get("abstention_reason") is not None:
                        errors.append(f"{label}: OK has reason")
                elif row.get("status") == "ABSTAIN":
                    if row.get("target_en_span") is not None or row.get("primary_translation") is not None:
                        errors.append(f"{label}: ABSTAIN values")
                    if not isinstance(row.get("abstention_reason"), str) or not row["abstention_reason"]:
                        errors.append(f"{label}: ABSTAIN reason")
                else:
                    errors.append(f"{label}: status {row.get('status')}")

                # Recompute changed native/SimAlign results from frozen evidence.
                if origin == "REEXTRACTED_FROM_FROZEN_ALIGNMENT" and method == "native":
                    start_byte = bergamot.utf16_to_utf8_offset(projection_row["sentence"], selected["start_utf16"])
                    end_byte = bergamot.utf16_to_utf8_offset(projection_row["sentence"], selected["end_utf16"])
                    span, reason = bergamot.native_extraction(bundle["raw_probe"][case_id], start_byte, end_byte)
                    expected = {
                        "status": "OK" if span is not None else "ABSTAIN",
                        "target_en_span": None if span is None else {k: span[k] for k in ("surface", "start", "end")},
                        "primary_translation": None if span is None else span["surface"],
                        "abstention_reason": reason,
                    }
                    if any(row.get(k) != v for k, v in expected.items()):
                        errors.append(f"{label}: native recomputation")
                if origin == "REEXTRACTED_FROM_FROZEN_ALIGNMENT" and method in {"argmax", "itermax"}:
                    key = "inter" if method == "argmax" else "itermax"
                    extraction = simalign.extract_target_span(
                        mt_text,
                        raw["target_tokens"],
                        raw["methods"][key]["pairs"],
                        len(raw["source_tokens"]),
                        source_indices(raw, selected),
                    )
                    span = extraction.get("target_span")
                    expected = {
                        "status": extraction["status"],
                        "target_en_span": span,
                        "primary_translation": None if span is None else span["surface"],
                        "abstention_reason": extraction.get("abstention_reason"),
                    }
                    if any(row.get(k) != v for k, v in expected.items()):
                        errors.append(f"{label}: {method} recomputation")
                if origin == "NEW_HTML_PROJECTION":
                    probe = probe_by_key.get((case_id, selected["start_utf16"], selected["end_utf16"]))
                    if probe is None:
                        errors.append(f"{label}: missing probe")
                    else:
                        expected = {
                            "status": probe["status"],
                            "target_en_span": probe["target_en_span"],
                            "primary_translation": None if probe["target_en_span"] is None else probe["target_en_span"]["surface"],
                            "abstention_reason": probe["abstention_reason"],
                        }
                        if any(row.get(k) != v for k, v in expected.items()):
                            errors.append(f"{label}: probe mismatch")
                        if evidence.get("html_probe_case_sha256") != probe["raw_probe_case_sha256"]:
                            errors.append(f"{label}: probe case hash")

                # 400-record baseline parity against accepted GENERALIZATION-01-B.
                if policy == "baseline":
                    baseline_parity["attempted"] += 1
                    b_row = bundle["b_predictions"][method][case_id]
                    parity = compare_parity(
                        b_row,
                        row["status"],
                        row.get("target_en_span"),
                        row.get("primary_translation"),
                        row.get("abstention_reason"),
                    )
                    if not parity["match"]:
                        baseline_parity["mismatched"] += 1
                        errors.append(f"{label}: baseline parity {parity['reasons']}")
                    else:
                        baseline_parity["matched"] += 1

    if total != 1200:
        errors.append(f"total records {total} != 1200")
    if len(file_hashes) != 12:
        errors.append(f"files {len(file_hashes)} != 12")
    if origins != {"REUSED_UNCHANGED_RESULT": 1024, "REEXTRACTED_FROM_FROZEN_ALIGNMENT": 132, "NEW_HTML_PROJECTION": 44}:
        errors.append(f"origins {dict(origins)}")
    if baseline_parity["attempted"] != 400 or baseline_parity["matched"] != 400:
        errors.append(f"baseline parity {baseline_parity}")

    report = {
        "schema_version": "mwe-e2e-validation-v1",
        "task": "MWE-SOURCE-UNIT-02",
        "status": "PASS" if not errors else "FAIL",
        "records": total,
        "files": len(file_hashes),
        "records_per_file": 100,
        "origins": dict(sorted(origins.items())),
        "status_counts": dict(sorted(statuses.items())),
        "baseline_parity": baseline_parity,
        "repeat_comparison": repeat["status"],
        "html_probes": {
            "requests": 23,
            "results": len(probes),
            "recomputed_policy_assignments": sum(len(row["policies"]) for row in probes),
            "results_sha256": sha256_file(args.html_probes / "html-probe-results.jsonl"),
            "raw_probe_sha256": sha256_file(args.html_probes / "raw-probe.jsonl"),
            "manifest_sha256": sha256_file(args.html_probes / "html-probe-manifest.json"),
        },
        "input_projection_sha256": "8652dc300ff19472afa9ea39f645472b5ce67dd7e0122c734c6f0f9cd1b2170d",
        "policy_manifest_sha256": policy_summary["manifest_sha256"],
        "mt_only_sha256": "597930444f1dd237074b18d28813de4c74e248f54fdfe080c09a6cf8ea07435b",
        "mwe_archive_sha256": MWE_ARCHIVE_SHA256,
        "b_archive_sha256": B_ARCHIVE_SHA256,
        "u_unique_sha256": "29151e335cb7643d47878e16440d9e410906f7625f3bf64df9ccbf667db63c97",
        "u_longest_sha256": "1aadd14c569abdf674319e586c4534da470f281388bdd7b669766645e6b37b82",
        "outputs": file_hashes,
        "errors": errors,
    }
    args.out.write_text(json.dumps(report, ensure_ascii=False, sort_keys=True, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"status": report["status"], "records": total, "errors": len(errors), "baseline": baseline_parity}))
    for error in errors[:20]:
        print(f"ERROR: {error}")
    return 0 if not errors else 2


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except E2EError as exc:
        print(f"BLOCKED: {exc}")
        raise SystemExit(2)
