#!/usr/bin/env python3
"""Gold-free validation for the two Bergamot prediction files.

This validates JSON Schema and the semantic rules implemented by the shared
prediction-contract validator, but passes `gold_record=None` so it never reads
or uses the gold draft. It also checks the identities that are specific to this
adapter: frozen input/case hashes, model/config hashes and the canonical
model-visible projection.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import sys
from collections import Counter
from pathlib import Path

EXPERIMENT_DIR = Path(__file__).resolve().parent
V2_DIR = EXPERIMENT_DIR.parent / "v2"
sys.path.insert(0, str(V2_DIR / "tools"))

from validate_predictions import validate_prediction  # noqa: E402

INPUT_SHA256 = "55745bd11ce77c4159ac5ec80e54ef6848baedd35bdb69965c42f31d718b3725"
MODEL_SHA256 = "4aed7734152ae0045d1a69ae49c86cfda18f53c61f90e95e1d1de1c7c7c3b033"
EXPECTED = {
    "predictions-native.jsonl": ("BERGAMOT-NATIVE-ALIGNMENT", "bergamot_native"),
    "predictions-html.jsonl": ("BERGAMOT-HTML-PROJECTION", "bergamot_html_projection"),
}


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def model_visible(row: dict) -> dict:
    tap = row["tap"]
    given = row.get("given_span") if row["input_mode"] == "given_span" else None
    return {
        "given_span": (
            {
                "end_utf16": given["end_utf16"],
                "start_utf16": given["start_utf16"],
                "surface": given["surface"],
            }
            if given is not None
            else None
        ),
        "sentence": row["sentence"],
        "tap": {
            "end_utf16": tap["end_utf16"],
            "start_utf16": tap["start_utf16"],
            "surface": tap["surface"],
        },
    }


def model_input_hash(row: dict) -> str:
    value = model_visible(row)
    return sha256_bytes(
        json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8")
    )


def load_inputs(path: Path) -> tuple[list[dict], dict[str, str]]:
    raw_lines = [line for line in path.read_text(encoding="utf-8").splitlines() if line.strip()]
    rows = [json.loads(line) for line in raw_lines]
    hashes = {row["case_id"]: sha256_bytes(line.encode("utf-8")) for row, line in zip(rows, raw_lines)}
    return rows, hashes


def validate_file(
    path: Path,
    inputs: dict[str, dict],
    line_hashes: dict[str, str],
    config_sha256: str,
    allow_subset: bool,
) -> list[str]:
    errors: list[str] = []
    records = [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines() if line.strip()]
    experiment_id, method = EXPECTED[path.name]
    ids = [record.get("case_id") for record in records]
    if len(ids) != len(set(ids)):
        errors.append(f"{path.name}: duplicate case ids")
    if not allow_subset:
        missing = sorted(set(inputs) - set(ids))
        extra = sorted(set(ids) - set(inputs))
        if missing:
            errors.append(f"{path.name}: missing case ids: {missing}")
        if extra:
            errors.append(f"{path.name}: unknown case ids: {extra}")
    for record in records:
        case_id = record.get("case_id")
        if case_id not in inputs:
            errors.append(f"{path.name}: {case_id}: not in frozen input")
            continue
        row = inputs[case_id]
        if record.get("experiment_id") != experiment_id:
            errors.append(f"{path.name}: {case_id}: wrong experiment_id {record.get('experiment_id')}")
        if record.get("alignment", {}).get("method") != method:
            errors.append(f"{path.name}: {case_id}: wrong alignment method")
        errors.extend(validate_prediction(record, row, gold_record=None, schema_validation=True))
        input_block = record.get("input", {})
        if input_block.get("input_sha256") != INPUT_SHA256:
            errors.append(f"{path.name}: {case_id}: wrong input_sha256")
        if input_block.get("case_sha256") != line_hashes[case_id]:
            errors.append(f"{path.name}: {case_id}: wrong case_sha256")
        if input_block.get("model_input_sha256") != model_input_hash(row):
            errors.append(f"{path.name}: {case_id}: wrong model_input_sha256")
        engine = record.get("engine", {})
        if engine.get("model_sha256") != MODEL_SHA256:
            errors.append(f"{path.name}: {case_id}: wrong model_sha256")
        if engine.get("config_sha256") != config_sha256:
            errors.append(f"{path.name}: {case_id}: wrong config_sha256")
    statuses = Counter(record.get("status") for record in records)
    print(f"{path.name}: {len(records)} records, statuses={dict(sorted(statuses.items()))}")
    return errors


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", type=Path, default=V2_DIR / "dev-input.jsonl")
    parser.add_argument("--config", type=Path, default=EXPERIMENT_DIR / "config.yml")
    parser.add_argument("--allow-subset", action="store_true")
    parser.add_argument("predictions", nargs="+", type=Path)
    args = parser.parse_args()

    input_bytes = args.input.read_bytes()
    if sha256_bytes(input_bytes) != INPUT_SHA256:
        raise SystemExit("frozen input hash changed")
    rows, line_hashes = load_inputs(args.input)
    inputs = {row["case_id"]: row for row in rows}
    config_sha256 = sha256_bytes(args.config.read_bytes())
    errors: list[str] = []
    for path in args.predictions:
        errors.extend(validate_file(path, inputs, line_hashes, config_sha256, args.allow_subset))
    if errors:
        print(f"FAIL: {len(errors)} errors", file=sys.stderr)
        for error in errors:
            print(f"  {error}", file=sys.stderr)
        return 1
    print("OK: gold-free adapter validation passed")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
