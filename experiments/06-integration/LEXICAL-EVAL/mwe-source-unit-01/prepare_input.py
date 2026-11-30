#!/usr/bin/env python3
"""Create the 100-record tap-only projection from the frozen A2 input."""

from __future__ import annotations

import argparse
import json
from pathlib import Path

from mwe_core import (
    EXPECTED_TAP_ONLY,
    INPUT_SHA256,
    MweError,
    canonical_json,
    check_span,
    load_tap_only,
    sha256_bytes,
)

BASE_DIR = Path(__file__).resolve().parent
DEFAULT_INPUT = Path(
    "/Users/gregorymatasov/Open Code Projects/ReaderHuider/worktrees/"
    "lexical-generalization-01/experiments/06-integration/LEXICAL-EVAL/"
    "generalization-01/local-artifacts/final/generalization-input.jsonl"
)


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--input", type=Path, default=DEFAULT_INPUT)
    parser.add_argument("--out-dir", type=Path, default=BASE_DIR / "local-artifacts" / "input")
    args = parser.parse_args()
    args.out_dir.mkdir(parents=True, exist_ok=True)
    rows, info = load_tap_only(args.input)
    payload = b"".join(canonical_json(row) + b"\n" for row in rows)
    path = args.out_dir / "input-tap-only.jsonl"
    path.write_bytes(payload)
    manifest = {
        "schema_version": "mwe-source-input-manifest-v1",
        "task": "MWE-SOURCE-UNIT-01",
        "source_input_sha256": INPUT_SHA256,
        "source_records": 120,
        "tap_only_records": len(rows),
        "projection_sha256": info["sha256"],
        "projection_bytes": info["bytes"],
        "fields": ["case_id", "sentence", "tap"],
        "given_span_retained": False,
        "reviewer_metadata_read": False,
        "records": len(rows),
    }
    (args.out_dir / "input-manifest.json").write_text(
        json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    print(
        json.dumps(
            {
                "status": "OK",
                "records": len(rows),
                "projection_sha256": info["sha256"],
                "projection_bytes": info["bytes"],
                "output": str(path),
            },
            sort_keys=True,
        )
    )
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except MweError as exc:
        raise SystemExit(f"BLOCKED: {exc}")
