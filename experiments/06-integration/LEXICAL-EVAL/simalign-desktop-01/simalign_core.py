#!/usr/bin/env python3
"""Deterministic tokenization, offset conversion and lexical extraction.

This module does not load a model. It implements the frozen SIMALIGN-DESKTOP-01
tokenizer and extraction rule so the same code can be unit-tested without
inference.
"""

from __future__ import annotations

import hashlib
import json
import re
from typing import Any, Iterable

import regex

TOKEN_PATTERN = r"[\p{L}\p{M}\p{N}]+(?:['’][\p{L}\p{M}\p{N}]+)*|[^\s]"
TOKEN_RE = regex.compile(TOKEN_PATTERN)
LEXICAL_RE = regex.compile(r"[\p{L}\p{M}\p{N}]")

TOKENIZER_DESCRIPTION = (
    "single fixed Unicode-aware regex for Spanish and English: "
    "[\p{L}\p{M}\p{N}]+(?:['’][\p{L}\p{M}\p{N}]+)*|[^\s]; original text "
    "preserved; no lowercasing or normalization; punctuation separate except "
    "internal apostrophes; offsets from regex match positions"
)
OFFSET_CONVERSION = (
    "fixed regex word tokens in Unicode code points; code-point offsets "
    "converted to UTF-16 code units (half-open ranges); target span sliced in "
    "UTF-16 and verified against the exact original English MT text"
)


class InputError(ValueError):
    """Invalid frozen input or selected source span."""


class InvalidEvidence(ValueError):
    """Invalid upstream alignment output or target token evidence."""


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sha256_text(text: str) -> str:
    return sha256_bytes(text.encode("utf-8"))


def canonical_json(value: Any) -> bytes:
    return json.dumps(
        value, ensure_ascii=False, sort_keys=True, separators=(",", ":")
    ).encode("utf-8")


def utf16_len(text: str) -> int:
    return len(text.encode("utf-16-le")) // 2


def _offset_tables(text: str) -> tuple[list[int], dict[int, int]]:
    cp_to_u16 = [0]
    u16_to_cp: dict[int, int] = {0: 0}
    total = 0
    for index, char in enumerate(text, start=1):
        total += 2 if ord(char) > 0xFFFF else 1
        cp_to_u16.append(total)
        u16_to_cp[total] = index
    return cp_to_u16, u16_to_cp


def utf16_slice(text: str, start: int, end: int) -> str:
    """Slice by UTF-16 code units; reject offsets inside a surrogate pair."""
    if not isinstance(start, int) or not isinstance(end, int):
        raise InputError("UTF-16 offsets must be integers")
    if start < 0 or end < start or end > utf16_len(text):
        raise InputError(f"UTF-16 range [{start},{end}) out of bounds")
    _, u16_to_cp = _offset_tables(text)
    if start not in u16_to_cp or end not in u16_to_cp:
        raise InputError(f"UTF-16 range [{start},{end}) splits a surrogate pair")
    return text[u16_to_cp[start] : u16_to_cp[end]]


def tokenize(text: str) -> list[dict[str, Any]]:
    """Tokenize with the frozen regex and return surfaces plus both offsets."""
    if not isinstance(text, str):
        raise InputError("text must be a string")
    cp_to_u16, _ = _offset_tables(text)
    tokens: list[dict[str, Any]] = []
    previous_end = 0
    for index, match in enumerate(TOKEN_RE.finditer(text)):
        surface = match.group(0)
        if not surface:
            raise InvalidEvidence("empty token match")
        if match.start() < previous_end:
            raise InvalidEvidence("overlapping token matches")
        previous_end = match.end()
        start_cp, end_cp = match.start(), match.end()
        if text[start_cp:end_cp] != surface:
            raise InvalidEvidence("token surface does not match exact text slice")
        tokens.append(
            {
                "index": index,
                "surface": surface,
                "start_utf16": cp_to_u16[start_cp],
                "end_utf16": cp_to_u16[end_cp],
            }
        )
    if not tokens:
        raise InputError("text produced no tokens")
    for token in tokens:
        if utf16_slice(text, token["start_utf16"], token["end_utf16"]) != token["surface"]:
            raise InvalidEvidence(
                f"token {token['index']} failed UTF-16 round-trip validation"
            )
    return tokens


def is_lexical(surface: str) -> bool:
    return LEXICAL_RE.search(surface) is not None


def parse_source_span(text: str, span: Any, label: str) -> dict[str, Any]:
    """Validate and normalize a tap or given span from the frozen input."""
    if not isinstance(span, dict):
        raise InputError(f"{label} must be an object")
    required = {"surface", "start_utf16", "end_utf16"}
    if set(span) != required:
        raise InputError(f"{label} must have exactly {sorted(required)}")
    surface = span["surface"]
    start = span["start_utf16"]
    end = span["end_utf16"]
    if not isinstance(surface, str) or not surface:
        raise InputError(f"{label}.surface must be a non-empty string")
    if not isinstance(start, int) or not isinstance(end, int):
        raise InputError(f"{label} offsets must be integers")
    if start < 0 or end <= start or end > utf16_len(text):
        raise InputError(f"{label} offsets [{start},{end}) out of bounds")
    actual = utf16_slice(text, start, end)
    if actual != surface:
        raise InputError(
            f"{label} surface mismatch: {actual!r} != {surface!r}"
        )
    if surface != surface.strip():
        raise InputError(f"{label} has leading/trailing whitespace")
    return {"surface": surface, "start": start, "end": end}


def overlapping_source_indices(
    tokens: list[dict[str, Any]], start: int, end: int
) -> list[int]:
    """Token indices overlapping a half-open UTF-16 source span."""
    return [
        token["index"]
        for token in tokens
        if token["start_utf16"] < end and token["end_utf16"] > start
    ]


def _validate_pairs(
    pairs: Iterable[Any], source_count: int, target_count: int
) -> list[list[int]]:
    normalized: list[list[int]] = []
    for pair in pairs:
        if not isinstance(pair, (list, tuple)) or len(pair) != 2:
            raise InvalidEvidence(f"alignment pair is not a 2-item sequence: {pair!r}")
        source, target = pair
        if not isinstance(source, int) or not isinstance(target, int):
            raise InvalidEvidence(f"alignment pair indices must be integers: {pair!r}")
        if not (0 <= source < source_count):
            raise InvalidEvidence(f"source index {source} out of range")
        if not (0 <= target < target_count):
            raise InvalidEvidence(f"target index {target} out of range")
        normalized.append([source, target])
    return normalized


def extract_target_span(
    target_text: str,
    target_tokens: list[dict[str, Any]],
    pairs: Iterable[Any],
    source_count: int,
    selected_source_indices: Iterable[int],
) -> dict[str, Any]:
    """Apply the frozen lexical extraction rule for one alignment method."""
    normalized_pairs = _validate_pairs(pairs, source_count, len(target_tokens))
    selected = set(selected_source_indices)
    if any(index < 0 or index >= source_count for index in selected):
        raise InvalidEvidence("selected source index out of range")

    linked = sorted({target for source, target in normalized_pairs if source in selected})
    linked_surfaces = [target_tokens[i]["surface"] for i in linked]

    retained = list(linked)
    trimmed_left: list[int] = []
    trimmed_right: list[int] = []
    while retained and not is_lexical(target_tokens[retained[0]]["surface"]):
        trimmed_left.append(retained.pop(0))
    while retained and not is_lexical(target_tokens[retained[-1]]["surface"]):
        trimmed_right.append(retained.pop())

    result: dict[str, Any] = {
        "linked_target_indices": linked,
        "linked_target_surfaces": linked_surfaces,
        "trimmed_leading_punctuation_indices": trimmed_left,
        "trimmed_trailing_punctuation_indices": trimmed_right,
        "retained_target_indices": retained,
        "retained_target_surfaces": [target_tokens[i]["surface"] for i in retained],
        "status": "ABSTAIN",
        "abstention_reason": None,
        "target_span": None,
    }

    if not retained:
        result["abstention_reason"] = "NO_ALIGNED_TARGET_TOKEN"
        return result

    retained_set = set(retained)
    for index in range(retained[0], retained[-1] + 1):
        if index not in retained_set and is_lexical(target_tokens[index]["surface"]):
            result["abstention_reason"] = "DISCONTIGUOUS_TARGET_ALIGNMENT"
            return result

    start = target_tokens[retained[0]]["start_utf16"]
    end = target_tokens[retained[-1]]["end_utf16"]
    surface = utf16_slice(target_text, start, end)
    if surface != target_text[
        _cp_for_u16(target_text, start) : _cp_for_u16(target_text, end)
    ]:
        raise InvalidEvidence("target span slice failed code-point cross-check")
    if not surface:
        raise InvalidEvidence("empty target span")
    result.update(
        {
            "status": "OK",
            "target_span": {"surface": surface, "start": start, "end": end},
        }
    )
    return result


def _cp_for_u16(text: str, offset: int) -> int:
    cp_to_u16, _ = _offset_tables(text)
    try:
        return cp_to_u16.index(offset)
    except ValueError as exc:
        raise InputError(f"UTF-16 offset {offset} is not a code-point boundary") from exc


def build_model_input_projection(record: dict[str, Any]) -> dict[str, Any]:
    """Canonical v3 source projection; no case_id, gold, categories or checks."""
    return {
        "given_span": record["given_span"],
        "sentence": record["sentence"],
        "tap": record["tap"],
    }


def model_input_sha256(record: dict[str, Any]) -> str:
    return sha256_bytes(canonical_json(build_model_input_projection(record)))


def verify_frozen_mt(record: dict[str, Any]) -> None:
    if sha256_text(record["mt_text"]) != record["mt_sha256"]:
        raise InputError("MT text does not match the frozen SHA-256")


def ensure_unique_case_ids(records: Iterable[dict[str, Any]]) -> list[str]:
    ids = [record["case_id"] for record in records]
    if len(set(ids)) != len(ids):
        raise InputError("duplicate case IDs")
    return ids
