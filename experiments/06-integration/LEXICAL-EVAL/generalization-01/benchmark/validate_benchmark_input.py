#!/usr/bin/env python3
"""Validate the accepted A2 input for the B benchmark without inference."""

from __future__ import annotations

import argparse
import json
from pathlib import Path

from benchmark_common import (
    BERGAMOT_EVIDENCE,
    DATASET,
    INPUT_BYTES,
    INPUT_SHA256,
    SIMALIGN_EVIDENCE,
    validate_input,
)

BASE_DIR = Path(__file__).resolve().parent
DEFAULT_INPUT = BASE_DIR.parent / "local-artifacts" / "final" / "generalization-input.jsonl"


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--input", type=Path, default=DEFAULT_INPUT)
    parser.add_argument(
        "--manifest", type=Path, default=BASE_DIR / "benchmark-input.manifest.json"
    )
    args = parser.parse_args()
    bundle = validate_input(args.input)
    manifest = {
        "schema_version": "generalization-benchmark-input-manifest-v1",
        "benchmark": "GENERALIZATION-01-B",
        "dataset": DATASET,
        "status": "INPUT_VALIDATED",
        "input": {
            "sha256": INPUT_SHA256,
            "bytes": INPUT_BYTES,
            "records": bundle["records"],
            "unique_sentences": bundle["unique_sentences"],
            "tap_only": bundle["tap_only"],
            "given_span": bundle["given_span"],
            "mwe_pairs": bundle["mwe_pairs"],
        },
        "case_sha256": bundle["line_hashes"],
        "model_visible_sha256": bundle["model_hashes"],
        "source_reference": {
            "bergamot": BERGAMOT_EVIDENCE,
            "simalign": SIMALIGN_EVIDENCE,
        },
        "model_visible_fields": ["sentence", "tap", "given_span"],
        "reviewer_metadata_read": False,
        "inference_run": False,
    }
    args.manifest.write_text(
        json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    print(
        json.dumps(
            {
                "status": "OK",
                "input_sha256": INPUT_SHA256,
                "records": bundle["records"],
                "unique_sentences": bundle["unique_sentences"],
                "tap_only": bundle["tap_only"],
                "given_span": bundle["given_span"],
                "mwe_pairs": bundle["mwe_pairs"],
                "manifest": str(args.manifest),
            },
            sort_keys=True,
        )
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
