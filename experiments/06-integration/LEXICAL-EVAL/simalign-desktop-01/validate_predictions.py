#!/usr/bin/env python3
"""Gold-free structural and semantic validation for SIMALIGN-DESKTOP-01."""

from __future__ import annotations

import argparse
import json
import math
import sys
from pathlib import Path
from typing import Any

from jsonschema import Draft202012Validator

from simalign_core import (
    canonical_json,
    extract_target_span,
    model_input_sha256,
    overlapping_source_indices,
    parse_source_span,
    sha256_bytes,
    sha256_text,
    tokenize,
    utf16_len,
    utf16_slice,
)

BASE_DIR = Path(__file__).resolve().parent
DEV_INPUT_SHA256 = "55745bd11ce77c4159ac5ec80e54ef6848baedd35bdb69965c42f31d718b3725"
BERGAMOT_HTML_SHA256 = "39f497c489add2e1a5f2eb174aa408069f025a1e464df8c848949de9a7a1f2c3"
EXPERIMENT_TO_METHOD = {
    "SIMALIGN-ARGMAX-01": ("predictions-argmax.jsonl", "simalign_argmax", "inter"),
    "SIMALIGN-ITERMAX-01": ("predictions-itermax.jsonl", "simalign_itermax", "itermax"),
}
ALLOWED_ABSTENTIONS = {"NO_ALIGNED_TARGET_TOKEN", "DISCONTIGUOUS_TARGET_ALIGNMENT"}
FORBIDDEN_STATUS_WORDS = {"EXACT", "PARTIAL", "MISSING"}


class ValidationFailure(AssertionError):
    pass


def require(condition: bool, message: str) -> None:
    if not condition:
        raise ValidationFailure(message)


def read_jsonl(path: Path) -> list[dict[str, Any]]:
    require(path.exists(), f"missing file: {path}")
    data = path.read_bytes()
    require(data.endswith(b"\n"), f"{path}: missing final newline")
    lines = data.split(b"\n")[:-1]
    require(all(lines), f"{path}: empty JSONL line")
    return [json.loads(line.decode("utf-8")) for line in lines]


def load_json(path: Path) -> dict[str, Any]:
    require(path.exists(), f"missing file: {path}")
    return json.loads(path.read_text(encoding="utf-8"))


def validate_one(
    record: dict[str, Any],
    expected_file: str,
    expected_method: str,
    expected_key: str,
    alignment_by_id: dict[str, dict[str, Any]],
    metadata: dict[str, Any],
    schema_validator: Draft202012Validator,
) -> None:
    case_id = record.get("case_id")
    require(isinstance(case_id, str), "case_id must be a string")
    errors = sorted(schema_validator.iter_errors(record), key=lambda e: e.path)
    if errors:
        first = errors[0]
        where = "/".join(str(part) for part in first.path)
        raise ValidationFailure(f"{case_id} schema error at {where}: {first.message}")

    experiment_id = record["experiment_id"]
    require(experiment_id in EXPERIMENT_TO_METHOD, f"{case_id}: bad experiment ID")
    require(
        EXPERIMENT_TO_METHOD[experiment_id] == (expected_file, expected_method, expected_key),
        f"{case_id}: experiment/method/file mapping mismatch",
    )
    require(case_id in alignment_by_id, f"{case_id}: missing frozen alignment input")
    frozen = alignment_by_id[case_id]
    case_meta = metadata["cases"][case_id]

    inp = record["input"]
    require(inp["dataset"] == "lexical-eval-dev-v2", f"{case_id}: dataset")
    require(inp["input_mode"] == frozen["input_mode"], f"{case_id}: input_mode mismatch")
    require(inp["input_sha256"] == DEV_INPUT_SHA256, f"{case_id}: frozen input hash")
    require(inp["case_sha256"] == case_meta["case_sha256"], f"{case_id}: case hash")
    require(
        inp["model_input_sha256"] == case_meta["model_input_sha256"],
        f"{case_id}: model input hash",
    )
    require(
        inp["alignment_input_sha256"] == metadata["alignment_input_sha256"],
        f"{case_id}: alignment input hash",
    )
    require(
        inp["alignment_case_sha256"] == case_meta["alignment_case_sha256"],
        f"{case_id}: alignment case hash",
    )
    require(
        model_input_sha256(frozen) == case_meta["model_input_sha256"],
        f"{case_id}: canonical model input projection changed",
    )

    mt = record["machine_translation"]
    require(mt["text"] == frozen["mt_text"], f"{case_id}: changed MT text")
    require(mt["sha256"] == frozen["mt_sha256"], f"{case_id}: changed MT hash")
    require(sha256_text(mt["text"]) == mt["sha256"], f"{case_id}: MT text/hash mismatch")
    require(mt["coordinate_system"] == "utf16_code_units", f"{case_id}: target coords")
    require(mt["html_projection"] is None, f"{case_id}: unexpected Bergamot HTML projection")
    require(
        mt["mt_provenance"]["source_file_sha256"] == BERGAMOT_HTML_SHA256,
        f"{case_id}: MT provenance file hash",
    )
    require(
        mt["mt_provenance"]["source_experiment_id"] == "BERGAMOT-HTML-PROJECTION",
        f"{case_id}: MT provenance experiment",
    )

    alignment = record["alignment"]
    require(alignment["method"] == expected_method, f"{case_id}: alignment method")
    require(
        alignment["source_kind"]
        == ("tap" if frozen["input_mode"] == "tap_only" else "given_span"),
        f"{case_id}: source_kind",
    )
    selected = frozen["given_span"] if frozen["input_mode"] == "given_span" else frozen["tap"]
    source_span = parse_source_span(frozen["sentence"], selected, "frozen source span")
    require(alignment["source_span"] == source_span, f"{case_id}: source span changed")
    require(alignment["discovered_mwe_span"] is None, f"{case_id}: discovered MWE span must be null")
    require(alignment["source_coordinate_system"] == "utf16_code_units", f"{case_id}: source coords")
    require(alignment["target_coordinate_system"] == "utf16_code_units", f"{case_id}: target coords")
    expected_mwe = "UNSCORED" if frozen["input_mode"] == "tap_only" else "NOT_APPLICABLE_GIVEN"
    require(alignment["scoring"]["mwe_discovery"] == expected_mwe, f"{case_id}: MWE scoring")
    require(
        alignment["scoring"]["target_en_alignment"] == "NOT_EVALUATED",
        f"{case_id}: English alignment must be NOT_EVALUATED",
    )
    require(
        alignment["scoring"]["na_reason"] == "english_gold_not_annotated",
        f"{case_id}: N/A reason",
    )
    require(record["extracted"]["alternatives"] == [], f"{case_id}: alternatives must be empty")
    if record["extracted"]["primary"] is not None:
        require(record["extracted"]["primary"]["score"] is None, f"{case_id}: primary score")
        require(
            record["extracted"]["primary"]["source_mwe_span"] is None,
            f"{case_id}: source MWE span",
        )

    raw = mt["raw_alignment"]
    status = record["status"]
    if status in {"ERROR", "INVALID"}:
        require(raw is None, f"{case_id}: failed case must not carry raw alignment")
        require(record["error"] is not None, f"{case_id}: failed case needs error")
        require(record["extracted"]["primary"] is None, f"{case_id}: failed case has primary")
        require(alignment["target_en_span"] is None, f"{case_id}: failed case has target span")
        require(
            alignment["evidence_status"] == "MISSING", f"{case_id}: failed evidence status"
        )
        return
    require(record["error"] is None, f"{case_id}: non-failed case has error")
    require(raw is not None, f"{case_id}: missing raw alignment")
    require(raw["aligner"] == "simalign", f"{case_id}: raw aligner")
    require(raw["method_key"] == expected_key, f"{case_id}: raw method key")
    require(raw["pairs"] == raw["all_pairs"], f"{case_id}: raw pair copies differ")

    source_tokens = tokenize(frozen["sentence"])
    target_tokens = tokenize(frozen["mt_text"])
    require(raw["source_tokens"] == source_tokens, f"{case_id}: source token table")
    require(raw["target_tokens"] == target_tokens, f"{case_id}: target token table")
    source_indices = overlapping_source_indices(
        source_tokens, source_span["start"], source_span["end"]
    )
    require(
        alignment["source_token_indices"] == source_indices,
        f"{case_id}: selected source token indices",
    )
    require(
        sha256_bytes(canonical_json(raw)) == alignment["raw_alignment_sha256"],
        f"{case_id}: raw alignment evidence hash",
    )

    # Recompute the frozen rule from the preserved upstream pairs.
    expected = extract_target_span(
        frozen["mt_text"],
        target_tokens,
        raw["pairs"],
        len(source_tokens),
        source_indices,
    )
    require(
        alignment["linked_target_indices"] == expected["linked_target_indices"],
        f"{case_id}: linked target indices",
    )
    require(
        alignment["linked_target_surfaces"] == expected["linked_target_surfaces"],
        f"{case_id}: linked target surfaces",
    )
    require(
        alignment["retained_target_indices"] == expected["retained_target_indices"],
        f"{case_id}: retained target indices",
    )
    require(
        alignment["retained_target_surfaces"] == expected["retained_target_surfaces"],
        f"{case_id}: retained target surfaces",
    )
    require(
        alignment["abstention_reason"] == expected["abstention_reason"],
        f"{case_id}: abstention reason",
    )
    require(status == expected["status"], f"{case_id}: status does not match re-extraction")

    if status == "OK":
        span = expected["target_span"]
        require(alignment["target_en_span"] == span, f"{case_id}: target span")
        require(
            span == {
                "surface": utf16_slice(frozen["mt_text"], span["start"], span["end"]),
                "start": span["start"],
                "end": span["end"],
            },
            f"{case_id}: target span does not slice MT",
        )
        require(mt["extracted_target_spans"] == [span], f"{case_id}: extracted target spans")
        require(record["extracted"]["primary"] is not None, f"{case_id}: OK without primary")
        require(
            record["extracted"]["primary"]["translation"] == span["surface"],
            f"{case_id}: primary translation",
        )
        require(
            record["extracted"]["primary"]["target_en_span"] == span,
            f"{case_id}: primary target span",
        )
        require(alignment["evidence_status"] == "PRESENT", f"{case_id}: OK evidence status")
        require(alignment["abstention_reason"] is None, f"{case_id}: OK has abstention reason")
    else:
        require(status == "ABSTAIN", f"{case_id}: unexpected status")
        require(record["extracted"]["primary"] is None, f"{case_id}: ABSTAIN has primary")
        require(alignment["target_en_span"] is None, f"{case_id}: ABSTAIN has target span")
        require(mt["extracted_target_spans"] == [], f"{case_id}: ABSTAIN target spans")
        require(
            alignment["abstention_reason"] in ALLOWED_ABSTENTIONS,
            f"{case_id}: ABSTAIN reason",
        )
        require(alignment["evidence_status"] == "MISSING", f"{case_id}: ABSTAIN evidence status")

    require(
        not (FORBIDDEN_STATUS_WORDS & {status, alignment["scoring"]["target_en_alignment"]}),
        f"{case_id}: prediction self-assigns correctness",
    )


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--dir", type=Path, default=BASE_DIR)
    parser.add_argument(
        "--alignment-input", type=Path, default=BASE_DIR / "alignment-input.jsonl"
    )
    parser.add_argument(
        "--metadata", type=Path, default=BASE_DIR / "alignment-case-metadata.json"
    )
    parser.add_argument(
        "--schema", type=Path, default=BASE_DIR / "simalign-predictions-v1.schema.json"
    )
    parser.add_argument(
        "--expected-count",
        type=int,
        default=120,
        help="120 for full; 5 for smoke subset",
    )
    parser.add_argument(
        "--case-ids",
        default=None,
        help="optional comma-separated expected subset for smoke",
    )
    parser.add_argument("--skip-sidecars", action="store_true")
    args = parser.parse_args()

    alignment_records = read_jsonl(args.alignment_input)
    alignment_by_id = {r["case_id"]: r for r in alignment_records}
    require(len(alignment_by_id) == 120, "alignment input must have 120 unique cases")
    metadata = load_json(args.metadata)
    require(
        metadata["alignment_input_sha256"] == sha256_bytes(args.alignment_input.read_bytes()),
        "alignment input file hash changed",
    )
    schema = load_json(args.schema)
    Draft202012Validator.check_schema(schema)
    schema_validator = Draft202012Validator(schema)

    selected = None
    if args.case_ids:
        selected = [item.strip() for item in args.case_ids.split(",") if item.strip()]
    else:
        selected = [f"LEF-{number:04d}" for number in range(1, 121)]
    expected_ids = selected
    require(len(expected_ids) == args.expected_count, "expected-count/case-ids mismatch")

    all_predictions: dict[str, dict[str, dict[str, Any]]] = {}
    for experiment_id, (filename, method, key) in EXPERIMENT_TO_METHOD.items():
        path = args.dir / filename
        records = read_jsonl(path)
        require(len(records) == args.expected_count, f"{filename}: record count")
        ids = [record["case_id"] for record in records]
        require(len(set(ids)) == len(ids), f"{filename}: duplicate case IDs")
        require(set(ids) == set(expected_ids), f"{filename}: case ID set")
        require(ids == [case_id for case_id in expected_ids if case_id in set(ids)], f"{filename}: order")
        for record in records:
            validate_one(
                record,
                filename,
                method,
                key,
                alignment_by_id,
                metadata,
                schema_validator,
            )
        all_predictions[experiment_id] = {r["case_id"]: r for r in records}

    require(
        set(all_predictions["SIMALIGN-ARGMAX-01"])
        == set(all_predictions["SIMALIGN-ITERMAX-01"]),
        "method prediction case sets differ",
    )

    if not args.skip_sidecars:
        raw_records = read_jsonl(args.dir / "raw-alignments.jsonl")
        require(len(raw_records) == args.expected_count, "raw-alignments count")
        require(
            {r["case_id"] for r in raw_records} == set(expected_ids),
            "raw-alignments case set",
        )
        for raw in raw_records:
            case_id = raw["case_id"]
            require(raw["methods"].keys() == {"inter", "itermax"}, f"{case_id}: raw methods")
            for key, exp_id in (("inter", "SIMALIGN-ARGMAX-01"), ("itermax", "SIMALIGN-ITERMAX-01")):
                pred = all_predictions[exp_id][case_id]
                evidence = pred["machine_translation"]["raw_alignment"]
                require(
                    evidence["pairs"] == raw["methods"][key]["pairs"],
                    f"{case_id}/{key}: raw pairs differ from prediction",
                )

        model_inputs = read_jsonl(args.dir / "model-inputs.jsonl")
        require(len(model_inputs) == args.expected_count, "model-inputs count")
        require(
            {r["case_id"] for r in model_inputs} == set(expected_ids),
            "model-inputs case set",
        )
        for item in model_inputs:
            case_id = item["case_id"]
            frozen = alignment_by_id[case_id]
            if "error" in item:
                failed = all(
                    all_predictions[eid][case_id]["status"] in {"ERROR", "INVALID"}
                    for eid in EXPERIMENT_TO_METHOD
                )
                require(failed, f"{case_id}: model-input error without failed prediction")
                continue
            require(item["sentence"] == frozen["sentence"], f"{case_id}: model-input sentence")
            require(item["mt_text"] == frozen["mt_text"], f"{case_id}: model-input MT")
            require(item["source_tokens"] == tokenize(frozen["sentence"]), f"{case_id}: model-input source tokens")
            require(item["target_tokens"] == tokenize(frozen["mt_text"]), f"{case_id}: model-input target tokens")
            for side in ("source_model_input", "target_model_input"):
                model_input = item[side]
                require(model_input["length"] == len(model_input["input_ids"]), f"{case_id}: input length")
                require(model_input["length"] <= 512, f"{case_id}: truncation not detected")
                require(model_input["max_length"] == 512, f"{case_id}: max length")
                require(model_input["truncated"] is False, f"{case_id}: truncated flag")
                require(len(model_input["subtokens"]) == model_input["length"], f"{case_id}: subtokens")
                require(len(model_input["word_ids"]) == model_input["length"], f"{case_id}: word ids")
                require(sum(model_input["subtokens_per_word"]) + 2 == model_input["length"], f"{case_id}: subword counts")
                require(all(isinstance(token_id, int) and token_id >= 0 for token_id in model_input["input_ids"]), f"{case_id}: input ids")

    print(
        json.dumps(
            {
                "status": "OK",
                "records_per_method": args.expected_count,
                "methods": list(EXPERIMENT_TO_METHOD),
                "sidecars": "checked" if not args.skip_sidecars else "skipped",
                "alignment_input_sha256": metadata["alignment_input_sha256"],
            },
            sort_keys=True,
        )
    )
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except ValidationFailure as exc:
        print(f"VALIDATION FAILED: {exc}", file=sys.stderr)
        sys.exit(1)
