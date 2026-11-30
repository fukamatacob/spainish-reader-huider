#!/usr/bin/env python3
"""Reproduce the 400 GENERALIZATION-01-B tap-only baseline results from raw evidence."""

from __future__ import annotations

import json
from pathlib import Path

from e2e_core import (
    E2EError,
    METHODS,
    PROJECTION_SHA256,
    compare_parity,
    load_bundle,
    load_bergamot_reference,
    load_simalign_reference,
)

BASE_DIR = Path(__file__).resolve().parent


def main() -> int:
    bundle = load_bundle()
    bergamot = load_bergamot_reference()
    simalign = load_simalign_reference()
    mismatches = []
    counts = {method: {"attempted": 0, "matched": 0, "mismatched": 0} for method in METHODS}
    for row in bundle["projection"]:
        case_id = row["case_id"]
        sentence = row["sentence"]
        probe = bundle["raw_probe"][case_id]
        if probe.get("source_text") != sentence:
            raise E2EError(f"{case_id}: raw probe source text changed")
        start = bergamot.utf16_to_utf8_offset(sentence, row["tap"]["start_utf16"])
        end = bergamot.utf16_to_utf8_offset(sentence, row["tap"]["end_utf16"])

        native_span, native_error = bergamot.native_extraction(probe, start, end)
        native_translation = None if native_span is None else native_span["surface"]
        native_status = "OK" if native_span is not None else "ABSTAIN"
        parity = compare_parity(
            bundle["b_predictions"]["native"][case_id],
            native_status,
            None if native_span is None else {k: native_span[k] for k in ("surface", "start", "end")},
            native_translation,
            native_error,
        )
        counts["native"]["attempted"] += 1
        counts["native"]["matched" if parity["match"] else "mismatched"] += 1
        if not parity["match"]:
            mismatches.append({"case_id": case_id, "method": "native", "reasons": parity["reasons"]})

        html_span, html_error = bergamot.html_extraction(probe)
        html_translation = None if html_span is None else html_span["surface"]
        html_status = "OK" if html_span is not None else "ABSTAIN"
        parity = compare_parity(
            bundle["b_predictions"]["html"][case_id],
            html_status,
            None if html_span is None else {k: html_span[k] for k in ("surface", "start", "end")},
            html_translation,
            html_error,
        )
        counts["html"]["attempted"] += 1
        counts["html"]["matched" if parity["match"] else "mismatched"] += 1
        if not parity["match"]:
            mismatches.append({"case_id": case_id, "method": "html", "reasons": parity["reasons"]})

        raw = bundle["raw_alignments"][case_id]
        source_tokens = raw["source_tokens"]
        target_tokens = raw["target_tokens"]
        selected = simalign.overlapping_source_indices(
            source_tokens, row["tap"]["start_utf16"], row["tap"]["end_utf16"]
        )
        if not selected:
            raise E2EError(f"{case_id}: tap overlaps no SimAlign source token")
        for method, key in (("argmax", "inter"), ("itermax", "itermax")):
            extraction = simalign.extract_target_span(
                raw["mt_text"],
                target_tokens,
                raw["methods"][key]["pairs"],
                len(source_tokens),
                selected,
            )
            span = extraction.get("target_span")
            parity = compare_parity(
                bundle["b_predictions"][method][case_id],
                extraction["status"],
                span,
                None if span is None else span["surface"],
                extraction.get("abstention_reason"),
            )
            counts[method]["attempted"] += 1
            counts[method]["matched" if parity["match"] else "mismatched"] += 1
            if not parity["match"]:
                mismatches.append({"case_id": case_id, "method": method, "reasons": parity["reasons"]})

    total = sum(item["attempted"] for item in counts.values())
    matched = sum(item["matched"] for item in counts.values())
    report = {
        "schema_version": "mwe-e2e-baseline-parity-v1",
        "task": "MWE-SOURCE-UNIT-02",
        "status": "PASS" if matched == 400 and not mismatches else "FAIL",
        "b_archive_sha256": "686ea1d727c865993dcb9a785c59b209d460e9c895e0b82ce080f0ebb3e8e2e8",
        "input_projection_sha256": PROJECTION_SHA256,
        "attempted": total,
        "matched": matched,
        "mismatched": total - matched,
        "methods": counts,
        "mismatches": mismatches,
        "compared_fields": ["status", "primary_translation", "target_en_span", "abstention_reason"],
        "excluded_fields": ["timing", "memory", "orchestration metadata"],
    }
    (BASE_DIR / "baseline-parity.json").write_text(
        json.dumps(report, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps(report, ensure_ascii=False, sort_keys=True))
    return 0 if report["status"] == "PASS" else 2


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except E2EError as exc:
        print(f"BLOCKED: {exc}")
        raise SystemExit(2)
