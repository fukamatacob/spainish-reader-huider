#!/usr/bin/env python3
"""Build reused/re-extracted Native/SimAlign results and HTML probe requests."""

from __future__ import annotations

import argparse
import collections
import json
import time
from pathlib import Path
from typing import Any

from e2e_core import (
    B_ARCHIVE_SHA256,
    BASE_DIR,
    E2EError,
    METHODS,
    MWE_ARCHIVE_SHA256,
    POLICIES,
    canonical_json,
    load_bundle,
    load_bergamot_reference,
    load_simalign_reference,
    read_jsonl,
    sha256_bytes,
    sha256_file,
    write_jsonl,
)
from mwe_core import check_span

BASE = BASE_DIR


def source_indices(raw: dict[str, Any], span: dict[str, Any]) -> list[int]:
    return [
        token["index"]
        for token in raw["source_tokens"]
        if token["start_utf16"] < span["end_utf16"] and token["end_utf16"] > span["start_utf16"]
    ]


def native_subword_indices(probe: dict[str, Any], start_byte: int, end_byte: int) -> list[int]:
    return [
        token["word"]
        for token in probe["source_tokens"]
        if token["begin"] < end_byte and token["end"] > start_byte
    ]


def b_reason(method: str, record: dict[str, Any]) -> str | None:
    if record["status"] != "ABSTAIN":
        return None
    if method in {"native", "html"}:
        return record.get("raw_output", {}).get("selection_error")
    return record.get("alignment", {}).get("abstention_reason")


def b_result(method: str, record: dict[str, Any]) -> dict[str, Any]:
    primary = record["extracted"]["primary"]
    target = record["alignment"].get("target_en_span")
    return {
        "status": record["status"],
        "target_en_span": target,
        "primary_translation": None if primary is None else primary["translation"],
        "abstention_reason": b_reason(method, record),
    }


def make_record(
    *,
    case_id: str,
    method: str,
    policy: str,
    projection: dict[str, Any],
    policy_row: dict[str, Any],
    mt_text: str,
    mt_sha256: str,
    selected_source_indices: list[int],
    selected_native_indices: list[int] | None,
    result: dict[str, Any],
    origin: str,
    evidence_hashes: dict[str, Any],
    timing_ms: float | None,
) -> dict[str, Any]:
    return {
        "schema_version": "mwe-e2e-prediction-v1",
        "task": "MWE-SOURCE-UNIT-02",
        "case_id": case_id,
        "method": method,
        "policy": policy,
        "tap": projection["tap"],
        "source_selection_status": policy_row["selection_status"],
        "selected_source_span": policy_row["selected_span"],
        "selected_source_token_indices": selected_source_indices,
        "selected_native_subword_indices": selected_native_indices,
        "sentence_sha256": sha256_bytes(projection["sentence"].encode("utf-8")),
        "mt_text": mt_text,
        "mt_sha256": mt_sha256,
        "target_en_span": result["target_en_span"],
        "primary_translation": result["primary_translation"],
        "status": result["status"],
        "abstention_reason": result["abstention_reason"],
        "evidence_origin": origin,
        "evidence_hashes": evidence_hashes,
        "timing": None if timing_ms is None else {"extraction_ms": round(timing_ms, 3)},
    }


def main() -> int:
    args = argparse.Namespace()
    bundle = load_bundle()
    policy_summary = json.loads((BASE / "source-policy-summary.json").read_text(encoding="utf-8"))
    policy_manifest = read_jsonl(BASE / "local-artifacts" / "source-policy-manifest.jsonl")
    if sha256_file(BASE / "local-artifacts" / "source-policy-manifest.jsonl") != policy_summary["manifest_sha256"]:
        raise E2EError("policy manifest hash")
    parity = json.loads((BASE / "baseline-parity.json").read_text(encoding="utf-8"))
    if parity["status"] != "PASS" or parity["matched"] != 400:
        raise E2EError("baseline parity is not 400/400")
    bergamot = load_bergamot_reference()
    simalign = load_simalign_reference()
    policy_by_key = {(row["case_id"], row["policy"]): row for row in policy_manifest}
    if len(policy_by_key) != 300:
        raise E2EError("policy manifest records")

    native_files = {policy: [] for policy in POLICIES}
    simalign_files = {(method, policy): [] for method in ("argmax", "itermax") for policy in POLICIES}
    html_reused = []
    html_requests = {}
    origins = collections.Counter()
    status_counts = collections.Counter()
    reextract_times = []
    input_case_hashes = {row["case_id"]: sha256_bytes(canonical_json(row)) for row in bundle["projection"]}

    for projection in bundle["projection"]:
        case_id = projection["case_id"]
        sentence = projection["sentence"]
        probe = bundle["raw_probe"][case_id]
        raw_alignment = bundle["raw_alignments"][case_id]
        if probe["source_text"] != sentence or raw_alignment["mt_text"] != probe["translation"]:
            raise E2EError(f"{case_id}: source/MT identity")
        mt_text = probe["translation"]
        mt_sha = sha256_bytes(mt_text.encode("utf-8"))
        if mt_sha != raw_alignment["mt_sha256"]:
            raise E2EError(f"{case_id}: MT hash")
        for policy in POLICIES:
            policy_row = policy_by_key[(case_id, policy)]
            selected = policy_row["selected_span"]
            check_span(sentence, selected, f"{case_id}/{policy}: selected span")
            word_indices = source_indices(raw_alignment, selected)
            if not word_indices:
                raise E2EError(f"{case_id}/{policy}: selected span has no source token")
            start_byte = bergamot.utf16_to_utf8_offset(sentence, selected["start_utf16"])
            end_byte = bergamot.utf16_to_utf8_offset(sentence, selected["end_utf16"])
            evidence = {
                "b_archive_sha256": B_ARCHIVE_SHA256,
                "mwe_archive_sha256": MWE_ARCHIVE_SHA256,
                "policy_manifest_sha256": policy_summary["manifest_sha256"],
                "input_case_sha256": input_case_hashes[case_id],
                "raw_probe_case_sha256": sha256_bytes(canonical_json(probe)),
                "raw_alignment_case_sha256": sha256_bytes(canonical_json(raw_alignment)),
            }
            if policy_row["selected_is_tap"]:
                native = b_result("native", bundle["b_predictions"]["native"][case_id])
                native_origin = "REUSED_UNCHANGED_RESULT"
                native_ms = None
            else:
                started = time.perf_counter()
                span, error = bergamot.native_extraction(probe, start_byte, end_byte)
                native_ms = (time.perf_counter() - started) * 1000.0
                reextract_times.append(native_ms)
                native = {
                    "status": "OK" if span is not None else "ABSTAIN",
                    "target_en_span": None if span is None else {k: span[k] for k in ("surface", "start", "end")},
                    "primary_translation": None if span is None else span["surface"],
                    "abstention_reason": error,
                }
                native_origin = "REEXTRACTED_FROM_FROZEN_ALIGNMENT"
            native_files[policy].append(
                make_record(
                    case_id=case_id, method="native", policy=policy, projection=projection,
                    policy_row=policy_row, mt_text=mt_text, mt_sha256=mt_sha,
                    selected_source_indices=word_indices,
                    selected_native_indices=native_subword_indices(probe, start_byte, end_byte),
                    result=native, origin=native_origin, evidence_hashes=evidence, timing_ms=native_ms,
                )
            )
            origins[native_origin] += 1
            status_counts[f"native-{policy}-{native['status']}"] += 1

            for method, key in (("argmax", "inter"), ("itermax", "itermax")):
                if policy_row["selected_is_tap"]:
                    result = b_result(method, bundle["b_predictions"][method][case_id])
                    origin = "REUSED_UNCHANGED_RESULT"
                    timing = None
                else:
                    started = time.perf_counter()
                    extraction = simalign.extract_target_span(
                        mt_text, raw_alignment["target_tokens"],
                        raw_alignment["methods"][key]["pairs"], len(raw_alignment["source_tokens"]),
                        word_indices,
                    )
                    timing = (time.perf_counter() - started) * 1000.0
                    reextract_times.append(timing)
                    result = {
                        "status": extraction["status"],
                        "target_en_span": extraction.get("target_span"),
                        "primary_translation": None if extraction.get("target_span") is None else extraction["target_span"]["surface"],
                        "abstention_reason": extraction.get("abstention_reason"),
                    }
                    origin = "REEXTRACTED_FROM_FROZEN_ALIGNMENT"
                simalign_files[(method, policy)].append(
                    make_record(
                        case_id=case_id, method=method, policy=policy, projection=projection,
                        policy_row=policy_row, mt_text=mt_text, mt_sha256=mt_sha,
                        selected_source_indices=word_indices, selected_native_indices=None,
                        result=result, origin=origin, evidence_hashes=evidence, timing_ms=timing,
                    )
                )
                origins[origin] += 1
                status_counts[f"{method}-{policy}-{result['status']}"] += 1

            if policy_row["selected_is_tap"]:
                html = b_result("html", bundle["b_predictions"]["html"][case_id])
                html_reused.append(
                    make_record(
                        case_id=case_id, method="html", policy=policy, projection=projection,
                        policy_row=policy_row, mt_text=mt_text, mt_sha256=mt_sha,
                        selected_source_indices=word_indices, selected_native_indices=None,
                        result=html, origin="REUSED_UNCHANGED_RESULT", evidence_hashes=evidence, timing_ms=None,
                    )
                )
                origins["REUSED_UNCHANGED_RESULT"] += 1
                status_counts[f"html-{policy}-{html['status']}"] += 1
            else:
                key = (case_id, selected["start_utf16"], selected["end_utf16"])
                request = html_requests.get(key)
                if request is None:
                    request = {
                        "case_id": case_id,
                        "selected_span": selected,
                        "tap": projection["tap"],
                        "source_start_utf8": start_byte,
                        "source_end_utf8": end_byte,
                        "sentence_sha256": sha256_bytes(sentence.encode("utf-8")),
                        "mt_text_sha256": mt_sha,
                        "policies": [],
                    }
                    html_requests[key] = request
                request["policies"].append(policy)

    out = BASE / "local-artifacts" / "e2e"
    out.mkdir(parents=True, exist_ok=True)
    output_hashes = {}
    # Write native and SimAlign files.
    for policy in POLICIES:
        path = out / f"predictions-native-{policy}.jsonl"
        write_jsonl(path, native_files[policy])
        output_hashes[path.name] = sha256_bytes(path.read_bytes())
    for method in ("argmax", "itermax"):
        for policy in POLICIES:
            path = out / f"predictions-{method}-{policy}.jsonl"
            write_jsonl(path, simalign_files[(method, policy)])
            output_hashes[path.name] = sha256_bytes(path.read_bytes())
    html_reused_path = out / "html-reused-records.jsonl"
    write_jsonl(html_reused_path, html_reused)
    output_hashes[html_reused_path.name] = sha256_bytes(html_reused_path.read_bytes())
    request_list = sorted(html_requests.values(), key=lambda item: (item["case_id"], item["selected_span"]["start_utf16"], item["selected_span"]["end_utf16"]))
    request_path = out / "html-probe-requests.json"
    request_path.write_text(json.dumps(request_list, ensure_ascii=False, sort_keys=True, indent=2) + "\n", encoding="utf-8")
    output_hashes[request_path.name] = sha256_bytes(request_path.read_bytes())

    summary = {
        "schema_version": "mwe-e2e-build-summary-v1",
        "task": "MWE-SOURCE-UNIT-02",
        "status": "READY_FOR_HTML_PROBES",
        "input_projection_sha256": "8652dc300ff19472afa9ea39f645472b5ce67dd7e0122c734c6f0f9cd1b2170d",
        "policy_manifest_sha256": policy_summary["manifest_sha256"],
        "baseline_parity": {"attempted": 400, "matched": 400},
        "native_and_simalign_records": 900,
        "html_reused_records": len(html_reused),
        "html_probe_requests": len(request_list),
        "html_probe_policy_assignments": sum(len(item["policies"]) for item in request_list),
        "origins": dict(sorted(origins.items())),
        "status_counts": dict(sorted(status_counts.items())),
        "reextraction_ms": {
            "count": len(reextract_times),
            "min": min(reextract_times) if reextract_times else 0,
            "max": max(reextract_times) if reextract_times else 0,
            "mean": sum(reextract_times) / len(reextract_times) if reextract_times else 0,
        },
        "outputs": output_hashes,
        "notes": [
            "No new Bergamot probe was run.",
            "HTML changed spans are pending; no HTML predictions are claimed for them.",
            "Native and SimAlign changed spans were re-extracted from frozen raw evidence only.",
        ],
    }
    (out / "build-summary.json").write_text(json.dumps(summary, ensure_ascii=False, sort_keys=True, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(summary, ensure_ascii=False, sort_keys=True))
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except E2EError as exc:
        print(f"BLOCKED: {exc}")
        raise SystemExit(2)
