#!/usr/bin/env python3
"""Shared, model-free helpers for LEXICAL-GENERALIZATION-01-B."""

from __future__ import annotations

import hashlib
import json
import math
import statistics
import unicodedata
from collections import Counter
from pathlib import Path
from typing import Any

DATASET = "lexical-eval-generalization-v1"
BENCHMARK_ID = "GENERALIZATION-01-B"
INPUT_SHA256 = "50b2cacdbc4bee72a4eb0a94b6b16e1684686ff36e527772ae63b35cd7a4521e"
INPUT_BYTES = 47434
EXPECTED_RECORDS = 120
EXPECTED_IDS = [f"GEN-{number:04d}" for number in range(1, 121)]
METHOD_FILES = {
    "native": "predictions-native.jsonl",
    "html": "predictions-html.jsonl",
    "argmax": "predictions-argmax.jsonl",
    "itermax": "predictions-itermax.jsonl",
}
METHOD_IDS = {
    "native": "BERGAMOT-NATIVE-ALIGNMENT",
    "html": "BERGAMOT-HTML-PROJECTION",
    "argmax": "SIMALIGN-ARGMAX-01",
    "itermax": "SIMALIGN-ITERMAX-01",
}
INPUT_KEYS = {
    "schema_version",
    "dataset",
    "case_id",
    "language",
    "input_mode",
    "sentence",
    "tap",
    "given_span",
}
MT_KEYS = {"case_id", "sentence", "mt_text", "mt_sha256"}
ALIGNMENT_KEYS = {
    "case_id",
    "input_mode",
    "sentence",
    "tap",
    "given_span",
    "mt_text",
    "mt_sha256",
}
COMBINING = {"Mn", "Mc", "Me"}

BERGAMOT_EVIDENCE = {
    "reference_commit": "0fb5b289960ed2b9a7792ce4523491af9a8844c9",
    "engine_revision": "9271618ebbdc5d21ac4dc4df9e72beb7ce644774+local-build-compat-1",
    "engine_version": "v1.9.56 2781d73 2024-05-12 09:38:56 +0100",
    "model_sha256": "4aed7734152ae0045d1a69ae49c86cfda18f53c61f90e95e1d1de1c7c7c3b033",
    "model_bytes": 31561787,
    "vocab_sha256": "5ae254fa9b15aa182e70fd2a6186b1333c63a29a48043a9224c6aa4fcac058ad",
    "shortlist_sha256": "e2610211d3b9577d012638fe7e7e74ed7b4b708ce96b9e792e67c282a6492daa",
    "config_sha256": "c4e1236fa6e936350c3f4a47c20ac76cb82a2a185a323c0c1ce063f79eee7b1f",
    "probe_sha256": "f8f9cf716f93cca43ca3552b05065713319114022fa2d306f0eba5fb1f60b2b6",
    "probe_source_sha256": "97508f7a97f1ae04571f76cce4a4db6bbc7b7551d802a60e0dd22ea44f31564f",
    "adapter_sha256": "15042fb756cb5d49c17be0862c3b15c03786d9f2b2c25d28d3d3441e9a330ec1",
}
SIMALIGN_EVIDENCE = {
    "reference_commit": "993103065936721fb641ab5bf52dd601677c9b40",
    "upstream_commit": "ca1932a3655e54880f6f92b73c59100c171c31da",
    "upstream_tree": "5f99f17bc68db5d525e960644f6457c21e00f14b",
    "model_revision": "3f076fdb1ab68d5b2880cb87a0886f315b8146f8",
    "model_sha256": "876f584f15ebf14887dec17539c114bb99a032e96b9e72507a51c41e205337fc",
    "model_bytes": 714290682,
    "protocol_sha256": "dc13a6af27edc212dc70a31235f10732634fae6fbef5ce39782b21427def774c",
    "requirements_sha256": "6909eebfeb098155ccf8e23803b4603a4274ff6ddcc167e61ed1a7f4bc76defe",
    "adapter_sha256": "a10e84234ead87e09cee6a2d879d1149e9bc3f3f7a407690b01324cd721e5603",
    "core_sha256": "cae79b3120b5dc0e2490993cb8d633549187f3d057bf90f411046900a548d080",
}


class BenchmarkError(ValueError):
    pass


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sha256_text(text: str) -> str:
    return sha256_bytes(text.encode("utf-8"))


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def canonical_json(value: Any) -> bytes:
    return json.dumps(
        value, ensure_ascii=False, sort_keys=True, separators=(",", ":")
    ).encode("utf-8")


def read_jsonl_with_lines(path: Path) -> tuple[list[dict[str, Any]], list[bytes]]:
    data = path.read_bytes()
    if not data.endswith(b"\n"):
        raise BenchmarkError(f"{path}: missing final newline")
    lines = data.split(b"\n")[:-1]
    if any(not line for line in lines):
        raise BenchmarkError(f"{path}: empty JSONL line")
    return [json.loads(line.decode("utf-8")) for line in lines], lines


def read_jsonl(path: Path) -> list[dict[str, Any]]:
    return read_jsonl_with_lines(path)[0]


def write_jsonl(path: Path, records: list[dict[str, Any]], *, canonical: bool = False) -> None:
    if canonical:
        payload = b"".join(canonical_json(record) + b"\n" for record in records)
    else:
        payload = b"".join(
            json.dumps(record, ensure_ascii=False, separators=(",", ":")).encode("utf-8") + b"\n"
            for record in records
        )
    path.write_bytes(payload)


def u16_to_cp(text: str) -> dict[int, int]:
    mapping = {0: 0}
    value = 0
    for index, char in enumerate(text, start=1):
        value += 2 if ord(char) > 0xFFFF else 1
        mapping[value] = index
    return mapping


def check_span(text: str, span: Any, label: str) -> None:
    if not isinstance(span, dict):
        raise BenchmarkError(f"{label}: span is not an object")
    if set(span) == {"surface", "start_utf16", "end_utf16"}:
        start_key, end_key = "start_utf16", "end_utf16"
    elif set(span) == {"surface", "start", "end"}:
        start_key, end_key = "start", "end"
    else:
        raise BenchmarkError(f"{label}: span keys")
    surface = span["surface"]
    start = span[start_key]
    end = span[end_key]
    if not isinstance(surface, str) or not surface:
        raise BenchmarkError(f"{label}: empty surface")
    if not isinstance(start, int) or not isinstance(end, int):
        raise BenchmarkError(f"{label}: non-integer offsets")
    if start < 0 or end <= start:
        raise BenchmarkError(f"{label}: invalid range")
    mapping = u16_to_cp(text)
    if start not in mapping or end not in mapping:
        raise BenchmarkError(f"{label}: surrogate split")
    start_cp, end_cp = mapping[start], mapping[end]
    if text[start_cp:end_cp] != surface:
        raise BenchmarkError(f"{label}: UTF-16 slice mismatch")
    if surface and unicodedata.category(surface[0]) in COMBINING:
        raise BenchmarkError(f"{label}: starts with combining mark")
    if start_cp > 0 and unicodedata.category(text[start_cp - 1]) in COMBINING:
        raise BenchmarkError(f"{label}: starts inside combining sequence")
    if end_cp < len(text) and unicodedata.category(text[end_cp]) in COMBINING:
        raise BenchmarkError(f"{label}: ends inside combining sequence")


def model_visible(row: dict[str, Any]) -> dict[str, Any]:
    return {
        "given_span": row["given_span"],
        "sentence": row["sentence"],
        "tap": row["tap"],
    }


def model_input_sha256(row: dict[str, Any]) -> str:
    return sha256_bytes(canonical_json(model_visible(row)))


def pair_groups(rows: list[dict[str, Any]]) -> dict[str, list[dict[str, Any]]]:
    groups: dict[str, list[dict[str, Any]]] = {}
    for row in rows:
        groups.setdefault(row["sentence"], []).append(row)
    return groups


def pair_mt_conflicts(rows: list[dict[str, Any]]) -> list[dict[str, Any]]:
    groups: dict[str, list[dict[str, Any]]] = {}
    for row in rows:
        groups.setdefault(row["sentence"], []).append(row)
    conflicts = []
    for sentence, group in groups.items():
        if len(group) == 2 and (
            group[0]["mt_text"] != group[1]["mt_text"]
            or group[0]["mt_sha256"] != group[1]["mt_sha256"]
        ):
            conflicts.append(
                {
                    "case_ids": [item["case_id"] for item in group],
                    "mt_sha256": [item["mt_sha256"] for item in group],
                }
            )
    return conflicts


def span_contains(outer: dict[str, Any], inner: dict[str, Any]) -> bool:
    return (
        outer["start_utf16"] <= inner["start_utf16"]
        and inner["end_utf16"] <= outer["end_utf16"]
    )


def validate_input(path: Path) -> dict[str, Any]:
    data = path.read_bytes()
    if len(data) != INPUT_BYTES:
        raise BenchmarkError(f"input bytes {len(data)} != {INPUT_BYTES}")
    if sha256_bytes(data) != INPUT_SHA256:
        raise BenchmarkError("input SHA-256 changed")
    rows, lines = read_jsonl_with_lines(path)
    if len(rows) != EXPECTED_RECORDS:
        raise BenchmarkError(f"input records {len(rows)} != {EXPECTED_RECORDS}")
    ids = [row.get("case_id") for row in rows]
    if ids != EXPECTED_IDS:
        raise BenchmarkError("input case IDs/order changed")
    if len(set(ids)) != EXPECTED_RECORDS:
        raise BenchmarkError("duplicate case IDs")
    if len({row["sentence"] for row in rows}) != 100:
        raise BenchmarkError("unique sentence count != 100")
    modes = Counter(row["input_mode"] for row in rows)
    if modes != {"tap_only": 100, "given_span": 20}:
        raise BenchmarkError(f"input mode counts {dict(modes)}")
    for row in rows:
        if set(row) != INPUT_KEYS:
            raise BenchmarkError(f"{row.get('case_id')}: input keys")
        if row["schema_version"] != "lexical-eval-generalization-input-v1":
            raise BenchmarkError(f"{row['case_id']}: schema")
        if row["dataset"] != DATASET:
            raise BenchmarkError(f"{row['case_id']}: dataset")
        if row["language"] != "es":
            raise BenchmarkError(f"{row['case_id']}: language")
        if row["input_mode"] not in {"tap_only", "given_span"}:
            raise BenchmarkError(f"{row['case_id']}: mode")
        check_span(row["sentence"], row["tap"], f"{row['case_id']}: tap")
        if row["input_mode"] == "tap_only":
            if row["given_span"] is not None:
                raise BenchmarkError(f"{row['case_id']}: tap_only given_span")
        else:
            if not isinstance(row["given_span"], dict):
                raise BenchmarkError(f"{row['case_id']}: given_span missing")
            check_span(row["sentence"], row["given_span"], f"{row['case_id']}: given_span")
            if not span_contains(row["given_span"], row["tap"]):
                raise BenchmarkError(f"{row['case_id']}: tap not contained")

    groups = pair_groups(rows)
    if len(groups) != 100:
        raise BenchmarkError("sentence groups != 100")
    pair_count = 0
    for sentence, group in groups.items():
        if len(group) == 1:
            if group[0]["input_mode"] != "tap_only" or group[0]["given_span"] is not None:
                raise BenchmarkError("single sentence is not single-word tap_only")
        elif len(group) == 2:
            pair_count += 1
            if {group[0]["input_mode"], group[1]["input_mode"]} != {"tap_only", "given_span"}:
                raise BenchmarkError("MWE pair modes")
            if group[0]["tap"] != group[1]["tap"]:
                raise BenchmarkError("MWE pair tap mismatch")
            given = next(item for item in group if item["input_mode"] == "given_span")
            tap_only = next(item for item in group if item["input_mode"] == "tap_only")
            if given["given_span"] is None or tap_only["given_span"] is not None:
                raise BenchmarkError("MWE pair given_span")
            if not span_contains(given["given_span"], given["tap"]):
                raise BenchmarkError("MWE pair tap not contained")
        else:
            raise BenchmarkError(f"sentence group of {len(group)}")
    if pair_count != 20:
        raise BenchmarkError(f"MWE pairs {pair_count} != 20")

    line_hashes = {row["case_id"]: sha256_bytes(line) for row, line in zip(rows, lines)}
    model_hashes = {row["case_id"]: model_input_sha256(row) for row in rows}
    return {
        "rows": rows,
        "line_hashes": line_hashes,
        "model_hashes": model_hashes,
        "input_sha256": INPUT_SHA256,
        "bytes": len(data),
        "records": len(rows),
        "unique_sentences": len(groups),
        "tap_only": modes["tap_only"],
        "given_span": modes["given_span"],
        "mwe_pairs": pair_count,
    }


def validate_mt_only(path: Path, input_bundle: dict[str, Any]) -> list[dict[str, Any]]:
    rows = read_jsonl(path)
    inputs = input_bundle["rows"]
    if len(rows) != EXPECTED_RECORDS:
        raise BenchmarkError(f"MT records {len(rows)} != {EXPECTED_RECORDS}")
    if [row.get("case_id") for row in rows] != EXPECTED_IDS:
        raise BenchmarkError("MT case IDs/order")
    input_by_id = {row["case_id"]: row for row in inputs}
    for row in rows:
        if set(row) != MT_KEYS:
            raise BenchmarkError(f"{row.get('case_id')}: MT keys")
        if row["case_id"] not in input_by_id:
            raise BenchmarkError(f"{row['case_id']}: unknown MT case")
        if row["sentence"] != input_by_id[row["case_id"]]["sentence"]:
            raise BenchmarkError(f"{row['case_id']}: MT sentence changed")
        if not isinstance(row["mt_text"], str) or not row["mt_text"]:
            raise BenchmarkError(f"{row['case_id']}: empty MT")
        if sha256_text(row["mt_text"]) != row["mt_sha256"]:
            raise BenchmarkError(f"{row['case_id']}: MT hash")
    groups: dict[str, list[dict[str, Any]]] = {}
    for row in rows:
        groups.setdefault(row["sentence"], []).append(row)
    for sentence, group in groups.items():
        if len(group) == 2:
            if group[0]["mt_text"] != group[1]["mt_text"] or group[0]["mt_sha256"] != group[1]["mt_sha256"]:
                raise BenchmarkError("MWE pair MT differs")
    return rows


def build_alignment_input(
    input_bundle: dict[str, Any],
    mt_rows: list[dict[str, Any]],
    mt_only_sha256: str | None = None,
) -> tuple[list[dict[str, Any]], dict[str, Any]]:
    mt_by_id = {row["case_id"]: row for row in mt_rows}
    alignment = []
    for row in input_bundle["rows"]:
        mt = mt_by_id[row["case_id"]]
        alignment.append(
            {
                "case_id": row["case_id"],
                "input_mode": row["input_mode"],
                "sentence": row["sentence"],
                "tap": row["tap"],
                "given_span": row["given_span"],
                "mt_text": mt["mt_text"],
                "mt_sha256": mt["mt_sha256"],
            }
        )
    payload = b"".join(canonical_json(record) + b"\n" for record in alignment)
    metadata = {
        "schema_version": "generalization-simalign-input-metadata-v1",
        "dataset": DATASET,
        "input_sha256": input_bundle["input_sha256"],
        "mt_only_sha256": mt_only_sha256
        or sha256_bytes(b"".join(canonical_json(row) + b"\n" for row in mt_rows)),
        "alignment_input_sha256": sha256_bytes(payload),
        "cases": {
            row["case_id"]: {
                "case_sha256": input_bundle["line_hashes"][row["case_id"]],
                "model_input_sha256": input_bundle["model_hashes"][row["case_id"]],
                "alignment_case_sha256": sha256_bytes(canonical_json(record)),
            }
            for row, record in zip(input_bundle["rows"], alignment)
        },
    }
    return alignment, metadata


def localize_prediction(
    record: dict[str, Any],
    *,
    method: str,
    input_sha256: str,
    case_sha256: str,
) -> dict[str, Any]:
    localized = json.loads(json.dumps(record, ensure_ascii=False))
    localized["schema_version"] = "generalization-prediction-v1"
    localized["input"]["dataset"] = DATASET
    localized["input"]["benchmark_input_sha256"] = input_sha256
    localized["input"]["benchmark_case_sha256"] = case_sha256
    localized["benchmark"] = {
        "id": BENCHMARK_ID,
        "dataset": DATASET,
        "method": method,
        "method_id": METHOD_IDS[method],
    }
    return localized


def percentile(values: list[float], p: float) -> float:
    if not values:
        return 0.0
    ordered = sorted(values)
    index = max(0, math.ceil(p / 100.0 * len(ordered)) - 1)
    return ordered[index]


def latency_stats(values: list[float]) -> dict[str, float]:
    if not values:
        return {"count": 0}
    return {
        "count": len(values),
        "min": min(values),
        "p50": percentile(values, 50),
        "p95": percentile(values, 95),
        "max": max(values),
        "mean": statistics.fmean(values),
        "p95_method": "nearest-rank",
    }


def check_hashes(paths: dict[str, tuple[Path, str]]) -> list[str]:
    errors = []
    for name, (path, expected) in paths.items():
        if not path.exists():
            errors.append(f"missing {name}: {path}")
            continue
        actual = sha256_file(path)
        if actual != expected:
            errors.append(f"{name} hash {actual} != {expected}")
    return errors
