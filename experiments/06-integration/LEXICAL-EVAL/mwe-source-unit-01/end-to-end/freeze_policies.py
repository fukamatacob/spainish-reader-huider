#!/usr/bin/env python3
"""Freeze baseline/U-UNIQUE/U-LONGEST source-span mapping before extraction."""

from __future__ import annotations

import collections
import json
from pathlib import Path

from e2e_core import (
    BASE_DIR,
    E2EError,
    POLICIES,
    canonical_json,
    load_bundle,
    sha256_bytes,
    source_policy_records,
    write_jsonl,
)
from mwe_core import check_span


def main() -> int:
    bundle = load_bundle()
    records = source_policy_records(bundle)
    if len(records) != 300:
        raise E2EError("policy mapping must contain 300 records")
    expanded = collections.Counter()
    changed_spans = set()
    by_case_policy = {}
    for row in records:
        key = (row["case_id"], row["policy"])
        if key in by_case_policy:
            raise E2EError(f"duplicate policy record {key}")
        by_case_policy[key] = row
        check_span(bundle["projection_by_id"][row["case_id"]]["sentence"], row["selected_span"], key[1])
        if not (
            row["selected_span"]["start_utf16"] <= row["tap"]["start_utf16"]
            and row["selected_span"]["end_utf16"] >= row["tap"]["end_utf16"]
        ):
            raise E2EError(f"{key}: selected span does not contain tap")
        if not row["selected_is_tap"]:
            expanded[row["policy"]] += 1
            changed_spans.add((row["case_id"], row["selected_span"]["start_utf16"], row["selected_span"]["end_utf16"]))
    if expanded["u_unique"] != 21 or expanded["u_longest"] != 23:
        raise E2EError(f"expanded counts {dict(expanded)} != expected 21/23")
    if len(changed_spans) != 23:
        raise E2EError(f"unique changed case/span combinations {len(changed_spans)} != 23")
    path = BASE_DIR / "local-artifacts" / "source-policy-manifest.jsonl"
    write_jsonl(path, records)
    summary = {
        "schema_version": "mwe-e2e-source-policy-summary-v1",
        "task": "MWE-SOURCE-UNIT-02",
        "status": "FROZEN",
        "records": len(records),
        "policies": list(POLICIES),
        "records_per_policy": 100,
        "expanded_u_unique": expanded["u_unique"],
        "expanded_u_longest": expanded["u_longest"],
        "unique_changed_case_span_combinations": len(changed_spans),
        "manifest_sha256": sha256_bytes(path.read_bytes()),
        "manifest_bytes": len(path.read_bytes()),
        "u_unique_predictions_sha256": "29151e335cb7643d47878e16440d9e410906f7625f3bf64df9ccbf667db63c97",
        "u_longest_predictions_sha256": "1aadd14c569abdf674319e586c4534da470f281388bdd7b669766645e6b37b82",
        "input_projection_sha256": "8652dc300ff19472afa9ea39f645472b5ce67dd7e0122c734c6f0f9cd1b2170d",
        "mapping_contains_spans": "local-only",
    }
    (BASE_DIR / "source-policy-summary.json").write_text(
        json.dumps(summary, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps(summary, ensure_ascii=False, sort_keys=True))
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except E2EError as exc:
        print(f"BLOCKED: {exc}")
        raise SystemExit(2)
