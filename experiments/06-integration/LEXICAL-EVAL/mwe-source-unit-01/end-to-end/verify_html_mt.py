#!/usr/bin/env python3
"""Prove byte-identical plain MT for every authorized HTML probe."""

from __future__ import annotations

import argparse
import json
from pathlib import Path

from e2e_core import BASE_DIR, BERGAMOT_EXP, E2EError, load_bundle, read_jsonl, sha256_bytes, sha256_file


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--probes", type=Path, default=BASE_DIR / "local-artifacts/e2e/html-probes-run1")
    parser.add_argument("--out", type=Path, default=BASE_DIR / "local-artifacts/e2e/html-mt-identity.json")
    args = parser.parse_args()
    requests = json.loads((BASE_DIR / "local-artifacts/e2e/html-probe-requests.json").read_text(encoding="utf-8"))
    request_by_key = {
        (row["case_id"], row["selected_span"]["start_utf16"], row["selected_span"]["end_utf16"]): row
        for row in requests
    }
    results = read_jsonl(args.probes / "html-probe-results.jsonl")
    if len(results) != 23 or len(requests) != 23:
        raise E2EError("request/result count")
    bundle = load_bundle()
    rows = []
    for result in results:
        key = (result["case_id"], result["selected_span"]["start_utf16"], result["selected_span"]["end_utf16"])
        request = request_by_key.get(key)
        if request is None:
            raise E2EError(f"{key}: result without request")
        frozen = bundle["mt_only"][result["case_id"]]["mt_sha256"]
        actual = sha256_bytes(result["mt_text"].encode("utf-8"))
        rows.append(
            {
                "case_id": result["case_id"],
                "selected_start_utf16": key[1],
                "selected_end_utf16": key[2],
                "request_mt_sha256": request["mt_text_sha256"],
                "probe_mt_sha256": actual,
                "frozen_case_mt_sha256": frozen,
                "byte_identical": request["mt_text_sha256"] == actual == frozen,
            }
        )
    mismatches = [row for row in rows if not row["byte_identical"]]
    report = {
        "schema_version": "mwe-e2e-html-mt-identity-v1",
        "task": "MWE-SOURCE-UNIT-02",
        "status": "PASS" if not mismatches else "BLOCKED",
        "probes": len(rows),
        "byte_identical": len(rows) - len(mismatches),
        "mismatches": mismatches,
        "mt_only_file_sha256": sha256_file(BASE_DIR / "local-artifacts/b/mt-only.jsonl"),
        "probe_config_sha256": sha256_file(BERGAMOT_EXP / "config.yml"),
        "html_probe_results_sha256": sha256_file(args.probes / "html-probe-results.jsonl"),
        "rows": rows,
    }
    args.out.write_text(json.dumps(report, ensure_ascii=False, sort_keys=True, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"status": report["status"], "probes": len(rows), "mismatches": len(mismatches)}))
    return 0 if not mismatches else 2


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except E2EError as exc:
        print(f"BLOCKED: {exc}")
        raise SystemExit(2)
