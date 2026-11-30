#!/usr/bin/env python3
"""Run exact Bergamot HTML projections for changed source spans (after GO only)."""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

from e2e_core import (
    BASE_DIR,
    BERGAMOT_EXP,
    BERGAMOT_WT,
    E2EError,
    canonical_json,
    load_bergamot_reference,
    load_bundle,
    sha256_bytes,
    sha256_file,
    write_jsonl,
)


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--requests", type=Path, default=BASE_DIR / "local-artifacts/e2e/html-probe-requests.json")
    parser.add_argument("--out-dir", type=Path, default=BASE_DIR / "local-artifacts/e2e/html-probes")
    parser.add_argument("--check-only", action="store_true")
    args = parser.parse_args()
    requests = json.loads(args.requests.read_text(encoding="utf-8"))
    if len(requests) != 23:
        raise E2EError(f"HTML requests {len(requests)} != 23")
    bundle = load_bundle()
    projection = bundle["projection_by_id"]
    ref = load_bergamot_reference()
    probe = BERGAMOT_WT / ".bergamot-src/build-native/app/bergamot_probe"
    config = BERGAMOT_EXP / "config.yml"
    for path, expected in (
        (probe, ref.PROBE_SHA256 if hasattr(ref, "PROBE_SHA256") else "f8f9cf716f93cca43ca3552b05065713319114022fa2d306f0eba5fb1f60b2b6"),
        (config, "c4e1236fa6e936350c3f4a47c20ac76cb82a2a185a323c0c1ce063f79eee7b1f"),
    ):
        if not path.exists() or sha256_file(path) != expected:
            raise E2EError(f"reference file hash: {path}")
    if args.check_only:
        print(json.dumps({"status": "READY-FOR-HTML-PROBES", "requests": len(requests), "new_inference": False}, sort_keys=True))
        return 0
    rows = []
    for index, request in enumerate(requests, start=1):
        row = projection[request["case_id"]]
        rows.append(
            {
                "case_id": f"HTMLREQ-{index:03d}",
                "input_mode": "given_span",
                "sentence": row["sentence"],
                "tap": row["tap"],
                "given_span": request["selected_span"],
            }
        )
    args.out_dir.mkdir(parents=True, exist_ok=True)
    ref.EXPERIMENT_DIR = BERGAMOT_EXP.resolve()
    probes, meta, _, _ = ref.run_probe(probe, config, rows, args.out_dir)
    conflicts = []
    results = []
    for request, probe_record in zip(requests, probes):
        translation = probe_record["translation"]
        mt_sha = sha256_bytes(translation.encode("utf-8"))
        if mt_sha != request["mt_text_sha256"]:
            conflicts.append({"case_id": request["case_id"], "expected_mt": request["mt_text_sha256"], "actual_mt": mt_sha})
            continue
        html_span, html_error = ref.html_extraction(probe_record)
        results.append(
            {
                "case_id": request["case_id"],
                "selected_span": request["selected_span"],
                "policies": request["policies"],
                "mt_text": translation,
                "mt_sha256": mt_sha,
                "html_projection": probe_record["html_projection"],
                "target_en_span": None if html_span is None else {k: html_span[k] for k in ("surface", "start", "end")},
                "status": "OK" if html_span is not None else "ABSTAIN",
                "abstention_reason": html_error,
                "probe_total_ms": probe_record.get("total_ms"),
                "raw_probe_case_sha256": sha256_bytes(canonical_json(probe_record)),
            }
        )
    if conflicts:
        (args.out_dir / "mt-conflicts.json").write_text(json.dumps({"status": "BLOCKED", "conflicts": conflicts}, indent=2) + "\n", encoding="utf-8")
        print(json.dumps({"status": "BLOCKED", "conflicts": conflicts}, indent=2))
        return 2
    write_jsonl(args.out_dir / "html-probe-results.jsonl", results)
    manifest = {
        "schema_version": "mwe-e2e-html-probe-manifest-v1",
        "task": "MWE-SOURCE-UNIT-02",
        "status": "HTML_PROBES_COMPLETE",
        "requests": len(requests),
        "results": len(results),
        "probe": str(probe),
        "config": str(config),
        "probe_sha256": sha256_file(probe),
        "config_sha256": sha256_file(config),
        "model_load_ms": meta["model_load_ms"],
        "probe_wall_ms": meta["probe_wall_ms"],
        "peak_rss_kb": meta["peak_rss_kb"],
        "warmup": meta["warmup"],
        "mt_identity": "PASS",
        "raw_probe": "raw-probe.jsonl",
    }
    (args.out_dir / "html-probe-manifest.json").write_text(json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"status": "OK", "requests": len(requests), "results": len(results)}, sort_keys=True))
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except E2EError as exc:
        print(f"BLOCKED: {exc}")
        raise SystemExit(2)
