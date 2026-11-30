#!/usr/bin/env python3
"""B2 input preparation: join frozen B1 MT with the accepted A2 input."""

from __future__ import annotations

import argparse
import json
from pathlib import Path

from benchmark_common import (
    ALIGNMENT_KEYS,
    DATASET,
    INPUT_SHA256,
    build_alignment_input,
    canonical_json,
    read_jsonl,
    sha256_bytes,
    sha256_file,
    validate_input,
    validate_mt_only,
)

BASE_DIR = Path(__file__).resolve().parent
DEFAULT_INPUT = BASE_DIR.parent / "local-artifacts" / "final" / "generalization-input.jsonl"


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--input", type=Path, default=DEFAULT_INPUT)
    parser.add_argument("--mt-only", type=Path, required=True)
    parser.add_argument("--out-dir", type=Path, required=True)
    args = parser.parse_args()

    bundle = validate_input(args.input)
    mt_rows = validate_mt_only(args.mt_only, bundle)
    mt_only_sha = sha256_file(args.mt_only)
    alignment, metadata = build_alignment_input(bundle, mt_rows, mt_only_sha)
    payload = b"".join(canonical_json(record) + b"\n" for record in alignment)
    if sha256_bytes(payload) != metadata["alignment_input_sha256"]:
        raise SystemExit("alignment input hash self-check failed")

    args.out_dir.mkdir(parents=True, exist_ok=True)
    alignment_path = args.out_dir / "alignment-input.jsonl"
    metadata_path = args.out_dir / "alignment-case-metadata.json"
    alignment_path.write_bytes(payload)
    metadata_path.write_text(
        json.dumps(metadata, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    manifest = {
        "schema_version": "generalization-simalign-input-manifest-v1",
        "benchmark": "GENERALIZATION-01-B",
        "dataset": DATASET,
        "status": "B2_INPUT_READY",
        "input_sha256": INPUT_SHA256,
        "mt_only_sha256": mt_only_sha,
        "mt_only_bytes": args.mt_only.stat().st_size,
        "alignment_input_sha256": metadata["alignment_input_sha256"],
        "alignment_input_bytes": len(payload),
        "records": len(alignment),
        "fields": list(ALIGNMENT_KEYS),
        "mt_hash_checks": "PASS",
        "pair_mt_identity": "PASS",
        "model_input_fields": ["sentence", "tap", "given_span"],
    }
    (args.out_dir / "alignment-input.manifest.json").write_text(
        json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    print(
        json.dumps(
            {
                "status": "OK",
                "records": len(alignment),
                "mt_only_sha256": mt_only_sha,
                "alignment_input_sha256": metadata["alignment_input_sha256"],
                "out_dir": str(args.out_dir),
            },
            sort_keys=True,
        )
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
