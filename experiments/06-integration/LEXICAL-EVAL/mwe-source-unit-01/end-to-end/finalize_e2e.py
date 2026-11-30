#!/usr/bin/env python3
"""Finalize 12 end-to-end prediction files from reused/re-extracted/probed evidence."""

from __future__ import annotations

import argparse
import collections
import json
from pathlib import Path

from e2e_core import (
    BASE_DIR,
    B_ARCHIVE_SHA256,
    E2EError,
    MWE_ARCHIVE_SHA256,
    POLICIES,
    canonical_json,
    load_bundle,
    read_jsonl,
    sha256_bytes,
    sha256_file,
    write_jsonl,
)
from mwe_core import check_span, utf16_slice


def check_target_span(text: str, span: dict, label: str) -> None:
    if set(span) != {"surface", "start", "end"}:
        raise E2EError(f"{label}: target span keys")
    if utf16_slice(text, span["start"], span["end"]) != span["surface"]:
        raise E2EError(f"{label}: target span slice")

METHODS = ("native", "html", "argmax", "itermax")


def source_indices(raw: dict, span: dict) -> list[int]:
    return [
        token["index"]
        for token in raw["source_tokens"]
        if token["start_utf16"] < span["end_utf16"] and token["end_utf16"] > span["start_utf16"]
    ]


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--e2e-dir", type=Path, default=BASE_DIR / "local-artifacts/e2e")
    parser.add_argument("--html-probes", type=Path, required=True)
    parser.add_argument("--out-dir", type=Path, required=True)
    args = parser.parse_args()
    bundle = load_bundle()
    policy_summary = json.loads((BASE_DIR / "source-policy-summary.json").read_text(encoding="utf-8"))
    policy_rows = read_jsonl(BASE_DIR / "local-artifacts/source-policy-manifest.jsonl")
    policy_by_key = {(row["case_id"], row["policy"]): row for row in policy_rows}
    input_hashes = {row["case_id"]: sha256_bytes(canonical_json(row)) for row in bundle["projection"]}

    base_predictions = {}
    for method in ("native", "argmax", "itermax"):
        for policy in POLICIES:
            path = args.e2e_dir / f"predictions-{method}-{policy}.jsonl"
            records = read_jsonl(path)
            if len(records) != 100:
                raise E2EError(f"{path}: record count")
            base_predictions[(method, policy)] = {record["case_id"]: record for record in records}
    html_reused = {
        (record["case_id"], record["policy"]): record
        for record in read_jsonl(args.e2e_dir / "html-reused-records.jsonl")
    }
    probes = read_jsonl(args.html_probes / "html-probe-results.jsonl")
    probe_by_key = {
        (item["case_id"], item["selected_span"]["start_utf16"], item["selected_span"]["end_utf16"]): item
        for item in probes
    }
    if len(probes) != 23:
        raise E2EError("probe result count")

    args.out_dir.mkdir(parents=True, exist_ok=True)
    final = {}
    origins = collections.Counter()
    status_counts = collections.Counter()
    for method in METHODS:
        for policy in POLICIES:
            records = []
            for projection in bundle["projection"]:
                case_id = projection["case_id"]
                policy_row = policy_by_key[(case_id, policy)]
                selected = policy_row["selected_span"]
                if method != "html":
                    record = dict(base_predictions[(method, policy)][case_id])
                elif policy_row["selected_is_tap"]:
                    record = dict(html_reused[(case_id, policy)])
                else:
                    key = (case_id, selected["start_utf16"], selected["end_utf16"])
                    probe = probe_by_key.get(key)
                    if probe is None:
                        raise E2EError(f"{case_id}/{policy}: missing HTML probe")
                    raw = bundle["raw_alignments"][case_id]
                    target = probe["target_en_span"]
                    record = {
                        "schema_version": "mwe-e2e-prediction-v1",
                        "task": "MWE-SOURCE-UNIT-02",
                        "case_id": case_id,
                        "method": "html",
                        "policy": policy,
                        "tap": projection["tap"],
                        "source_selection_status": policy_row["selection_status"],
                        "selected_source_span": selected,
                        "selected_source_token_indices": source_indices(raw, selected),
                        "selected_native_subword_indices": None,
                        "sentence_sha256": sha256_bytes(projection["sentence"].encode("utf-8")),
                        "mt_text": probe["mt_text"],
                        "mt_sha256": probe["mt_sha256"],
                        "target_en_span": target,
                        "primary_translation": None if target is None else target["surface"],
                        "status": probe["status"],
                        "abstention_reason": probe["abstention_reason"],
                        "evidence_origin": "NEW_HTML_PROJECTION",
                        "evidence_hashes": {
                            "b_archive_sha256": B_ARCHIVE_SHA256,
                            "mwe_archive_sha256": MWE_ARCHIVE_SHA256,
                            "policy_manifest_sha256": policy_summary["manifest_sha256"],
                            "input_case_sha256": input_hashes[case_id],
                            "html_probe_case_sha256": probe["raw_probe_case_sha256"],
                            "html_probe_results_sha256": sha256_file(args.html_probes / "html-probe-results.jsonl"),
                        },
                        "timing": {"probe_total_ms": probe["probe_total_ms"]},
                    }
                check_span(projection["sentence"], record["selected_source_span"], f"{case_id}/{method}/{policy}: selected")
                if not (
                    record["selected_source_span"]["start_utf16"] <= record["tap"]["start_utf16"]
                    and record["selected_source_span"]["end_utf16"] >= record["tap"]["end_utf16"]
                ):
                    raise E2EError(f"{case_id}/{method}/{policy}: tap containment")
                if record["status"] == "OK":
                    if record["target_en_span"] is None or record["primary_translation"] is None:
                        raise E2EError(f"{case_id}/{method}/{policy}: OK null")
                    check_target_span(record["mt_text"], record["target_en_span"], f"{case_id}/{method}/{policy}: target")
                else:
                    if record["target_en_span"] is not None or record["primary_translation"] is not None:
                        raise E2EError(f"{case_id}/{method}/{policy}: ABSTAIN values")
                origins[record["evidence_origin"]] += 1
                status_counts[f"{method}-{policy}-{record['status']}"] += 1
                records.append(record)
            final[(method, policy)] = records
            path = args.out_dir / f"predictions-{method}-{policy}.jsonl"
            write_jsonl(path, records)

    outputs = {}
    for method in METHODS:
        for policy in POLICIES:
            path = args.out_dir / f"predictions-{method}-{policy}.jsonl"
            outputs[path.name] = sha256_bytes(path.read_bytes())
    manifest = {
        "schema_version": "mwe-e2e-final-manifest-v1",
        "task": "MWE-SOURCE-UNIT-02",
        "status": "COMPLETE",
        "input_projection_sha256": "8652dc300ff19472afa9ea39f645472b5ce67dd7e0122c734c6f0f9cd1b2170d",
        "policy_manifest_sha256": policy_summary["manifest_sha256"],
        "html_probe_results_sha256": sha256_file(args.html_probes / "html-probe-results.jsonl"),
        "records": 1200,
        "records_per_file": 100,
        "files": 12,
        "methods": list(METHODS),
        "policies": list(POLICIES),
        "origins": dict(sorted(origins.items())),
        "status_counts": dict(sorted(status_counts.items())),
        "outputs": outputs,
        "no_new_model_inference": True,
        "no_mbert_inference": True,
    }
    (args.out_dir / "final-manifest.json").write_text(
        json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({"status": "OK", "files": 12, "records": 1200, "origins": manifest["origins"]}, sort_keys=True))
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except E2EError as exc:
        print(f"BLOCKED: {exc}")
        raise SystemExit(2)
