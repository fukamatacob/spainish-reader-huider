#!/usr/bin/env python3
"""Freeze the 100-case tap/U-LONGEST input bundle for ALIGNER-COMPACT-01."""

from __future__ import annotations

import json
from pathlib import Path

from compact_common import (
    B_ARCHIVE_SHA256,
    BASE_DIR,
    BENCHMARK_ARCHIVE,
    INPUT_BUNDLE,
    LOCAL,
    MODEL_DIR,
    MWE02_R2_ARCHIVE_SHA256,
    POLICY_MANIFEST_SHA256,
    PROJECTION_SHA256,
    U_LONGEST_SHA256,
    MT_ONLY_SHA256,
    canonical_json,
    check_reference_identity,
    file_manifest,
    load_frozen_inputs,
    sha256_bytes,
    sha256_file,
    write_jsonl,
)


def main() -> int:
    checks = check_reference_identity()
    rows = load_frozen_inputs()
    input_sha = sha256_bytes(canonical_json(rows))
    expected_bytes = b"".join(canonical_json(row) + b"\n" for row in rows)
    out = INPUT_BUNDLE
    write_jsonl(out, rows)
    bundle_sha = sha256_file(out)
    if out.read_bytes() != expected_bytes:
        raise RuntimeError("input bundle write is not canonical")

    archive_checks = {}
    for label, path, expected in (
        ("generalization_01_b_archive", BENCHMARK_ARCHIVE, B_ARCHIVE_SHA256),
    ):
        actual = sha256_file(path) if path.exists() else None
        archive_checks[label] = {
            "path": str(path),
            "expected_sha256": expected,
            "actual_sha256": actual,
            "bytes": path.stat().st_size if path.exists() else None,
            "match": actual == expected,
        }
        if actual != expected:
            raise RuntimeError(f"{label} hash mismatch: {actual} != {expected}")

    mwe02_candidates: list[str] = []
    mwe02 = {
        "expected_sha256": MWE02_R2_ARCHIVE_SHA256,
        "found": False,
        "note": (
            "The coordinator-supplied MWE02-R2 archive is not present in this checkout. "
            "The input bundle is reconstructed from the accepted files whose hashes are "
            "explicitly listed in the task: policy manifest b1618374..., U-LONGEST "
            "1aadd14c..., MT-only 59793044..., projection 8652dc30...."
        ),
        "candidates": mwe02_candidates,
    }
    manifest = {
        "schema_version": "aligner-compact-input-v1",
        "task": "ALIGNER-COMPACT-01",
        "status": "FROZEN",
        "records": len(rows),
        "unique_case_ids": len({row["case_id"] for row in rows}),
        "policies": ["tap", "u_longest"],
        "source_policy_manifest_sha256": POLICY_MANIFEST_SHA256,
        "input_projection_sha256": PROJECTION_SHA256,
        "u_longest_predictions_sha256": U_LONGEST_SHA256,
        "mt_only_sha256": MT_ONLY_SHA256,
        "mwe02_r2_archive": mwe02,
        "reference": checks,
        "input_bundle": {
            "path": str(out),
            "bytes": out.stat().st_size,
            "sha256": bundle_sha,
            "canonical_payload_sha256": input_sha,
        },
        "archives": archive_checks,
    }
    (LOCAL / "input-manifest.json").write_text(
        json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({"status": "FROZEN", "records": len(rows), "sha256": bundle_sha}, sort_keys=True))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
