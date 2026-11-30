#!/usr/bin/env python3
"""Build the gold-free SimAlign input from frozen development data.

Reads the frozen v2 input and the accepted Bergamot HTML prediction file, but
only extracts the fields allowed by SIMALIGN-DESKTOP-01:

    case_id, machine_translation.text, machine_translation.sha256

Previous extracted translations, alignment matrices, statuses and gold are not
read. The output carries exactly the seven allowed fields per case.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import sys
from pathlib import Path

DEV_INPUT_SHA256 = "55745bd11ce77c4159ac5ec80e54ef6848baedd35bdb69965c42f31d718b3725"
BERGAMOT_HTML_SHA256 = "39f497c489add2e1a5f2eb174aa408069f025a1e464df8c848949de9a7a1f2c3"
EXPECTED_CASES = 120
ALIGNMENT_FIELDS = (
    "case_id",
    "input_mode",
    "sentence",
    "tap",
    "given_span",
    "mt_text",
    "mt_sha256",
)


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def canonical_json(value: object) -> bytes:
    return json.dumps(
        value, ensure_ascii=False, sort_keys=True, separators=(",", ":")
    ).encode("utf-8")


def read_jsonl_bytes(path: Path) -> tuple[bytes, list[dict], list[bytes]]:
    data = path.read_bytes()
    if not data.endswith(b"\n"):
        raise SystemExit(f"{path}: file does not end with a newline")
    lines = data.split(b"\n")[:-1]
    if any(not line for line in lines):
        raise SystemExit(f"{path}: empty JSONL line")
    records = [json.loads(line.decode("utf-8")) for line in lines]
    return data, records, lines


def fail(message: str) -> None:
    raise SystemExit(f"PREPARE FAILED: {message}")


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--dev-input",
        type=Path,
        default=Path("../v2/dev-input.jsonl"),
    )
    parser.add_argument(
        "--bergamot-html",
        type=Path,
        default=Path("../bergamot-desktop-01/predictions-html.jsonl"),
    )
    parser.add_argument("--out-dir", type=Path, default=Path("."))
    args = parser.parse_args()

    dev_bytes, dev_rows, dev_lines = read_jsonl_bytes(args.dev_input)
    html_bytes, html_rows, _ = read_jsonl_bytes(args.bergamot_html)

    dev_sha = sha256_bytes(dev_bytes)
    html_sha = sha256_bytes(html_bytes)
    if dev_sha != DEV_INPUT_SHA256:
        fail(f"dev-input SHA-256 {dev_sha} != {DEV_INPUT_SHA256}")
    if html_sha != BERGAMOT_HTML_SHA256:
        fail(f"bergamot HTML SHA-256 {html_sha} != {BERGAMOT_HTML_SHA256}")

    if len(dev_rows) != EXPECTED_CASES or len(html_rows) != EXPECTED_CASES:
        fail(f"expected {EXPECTED_CASES} rows, got {len(dev_rows)}/{len(html_rows)}")

    dev_by_id = {r["case_id"]: r for r in dev_rows}
    if len(dev_by_id) != EXPECTED_CASES:
        fail("duplicate case_id in dev input")
    if {r["case_id"] for r in html_rows} != set(dev_by_id):
        fail("Bergamot HTML case_id set differs from frozen input")

    html_by_id = {r["case_id"]: r for r in html_rows}
    alignment_records: list[dict] = []
    case_metadata: dict[str, dict] = {}
    mt_provenance: dict[str, dict] = {}

    for line, row in zip(dev_lines, dev_rows):
        case_id = row["case_id"]
        pred = html_by_id[case_id]
        mt = pred.get("machine_translation")
        if not isinstance(mt, dict):
            fail(f"{case_id}: missing machine_translation")
        text = mt.get("text")
        mt_sha = mt.get("sha256")
        if not isinstance(text, str) or not text:
            fail(f"{case_id}: empty or non-string MT text")
        if not isinstance(mt_sha, str):
            fail(f"{case_id}: missing MT sha256")
        actual_mt_sha = sha256_bytes(text.encode("utf-8"))
        if actual_mt_sha != mt_sha:
            fail(f"{case_id}: MT hash mismatch {actual_mt_sha} != {mt_sha}")

        sentence = row["sentence"]
        tap = row["tap"]
        given_span = row["given_span"]
        input_mode = row["input_mode"]
        if input_mode not in {"tap_only", "given_span"}:
            fail(f"{case_id}: unexpected input_mode {input_mode!r}")
        if input_mode == "tap_only" and given_span is not None:
            fail(f"{case_id}: tap_only with given_span")
        if input_mode == "given_span" and not isinstance(given_span, dict):
            fail(f"{case_id}: given_span mode without given_span")

        record = {
            "case_id": case_id,
            "input_mode": input_mode,
            "sentence": sentence,
            "tap": tap,
            "given_span": given_span,
            "mt_text": text,
            "mt_sha256": mt_sha,
        }
        if tuple(record) != ALIGNMENT_FIELDS:
            fail(f"{case_id}: internal field-order error")
        alignment_records.append(record)

        model_input = {
            "given_span": given_span,
            "sentence": sentence,
            "tap": tap,
        }
        case_sha = sha256_bytes(line)
        case_metadata[case_id] = {
            "case_sha256": case_sha,
            "model_input_sha256": sha256_bytes(canonical_json(model_input)),
            "alignment_case_sha256": sha256_bytes(canonical_json(record)),
        }
        mt_provenance[case_id] = {"mt_sha256": mt_sha}

    out_dir: Path = args.out_dir
    out_dir.mkdir(parents=True, exist_ok=True)
    alignment_path = out_dir / "alignment-input.jsonl"
    payload = b"".join(canonical_json(r) + b"\n" for r in alignment_records)
    alignment_path.write_bytes(payload)
    alignment_sha = sha256_bytes(payload)

    manifest = {
        "schema_version": "simalign-alignment-input-manifest-v1",
        "experiment_id": "SIMALIGN-DESKTOP-01",
        "base_commit": "0fb5b289960ed2b9a7792ce4523491af9a8844c9",
        "frozen_dev_input": {
            "path": "../v2/dev-input.jsonl",
            "sha256": dev_sha,
            "records": len(dev_rows),
        },
        "frozen_mt_predictions": {
            "path": "../bergamot-desktop-01/predictions-html.jsonl",
            "sha256": html_sha,
            "records": len(html_rows),
            "source_experiment_id": "BERGAMOT-HTML-PROJECTION",
            "allowed_fields_read": [
                "case_id",
                "machine_translation.text",
                "machine_translation.sha256",
            ],
        },
        "alignment_input": {
            "path": "alignment-input.jsonl",
            "sha256": alignment_sha,
            "records": len(alignment_records),
            "fields": list(ALIGNMENT_FIELDS),
        },
        "cases": case_metadata,
        "mt_provenance": mt_provenance,
    }
    (out_dir / "alignment-input.manifest.json").write_bytes(
        json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2).encode("utf-8")
        + b"\n"
    )
    (out_dir / "alignment-case-metadata.json").write_bytes(
        json.dumps(
            {
                "schema_version": "simalign-case-metadata-v1",
                "input_sha256": dev_sha,
                "predictions_sha256": html_sha,
                "alignment_input_sha256": alignment_sha,
                "cases": case_metadata,
            },
            ensure_ascii=False,
            sort_keys=True,
            indent=2,
        ).encode("utf-8")
        + b"\n"
    )

    print(
        json.dumps(
            {
                "status": "OK",
                "records": len(alignment_records),
                "input_sha256": dev_sha,
                "predictions_sha256": html_sha,
                "alignment_input_sha256": alignment_sha,
            },
            sort_keys=True,
        )
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
