#!/usr/bin/env python3
"""Dictionary-backed source span candidate generation primitives."""

from __future__ import annotations

import hashlib
import json
import unicodedata
from dataclasses import dataclass
from typing import Any, Iterable

import regex

TOKEN_PATTERN = r"[\p{L}\p{M}\p{N}]+(?:['’][\p{L}\p{M}\p{N}]+)*|[^\s]"
TOKEN_RE = regex.compile(TOKEN_PATTERN)
LEXICAL_RE = regex.compile(r"[\p{L}\p{M}\p{N}]")
COMBINING = {"Mn", "Mc", "Me"}
DATASET = "lexical-eval-generalization-v1"
INPUT_SHA256 = "50b2cacdbc4bee72a4eb0a94b6b16e1684686ff36e527772ae63b35cd7a4521e"
INPUT_BYTES = 47434
EXPECTED_TOTAL = 120
EXPECTED_TAP_ONLY = 100
DB_SHA256 = "07bf8e49d6d8169877adc12de90af53d80174acad615fc761844c2d2811aedc9"
DB_BYTES = 2159194112


class MweError(ValueError):
    pass


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sha256_text(text: str) -> str:
    return sha256_bytes(text.encode("utf-8"))


def sha256_file(path) -> str:
    import pathlib

    digest = hashlib.sha256()
    with pathlib.Path(path).open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def canonical_json(value: Any) -> bytes:
    return json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8")


def normalize_token(token: str) -> str:
    return unicodedata.normalize("NFC", token).casefold()


def normalize_surface(tokens: Iterable[str]) -> str:
    return " ".join(normalize_token(token) for token in tokens)


def is_lexical(token: str) -> bool:
    return LEXICAL_RE.search(token) is not None


def utf16_len(text: str) -> int:
    return len(text.encode("utf-16-le")) // 2


def _utf16_tables(text: str) -> tuple[list[int], dict[int, int]]:
    cp_to_u16 = [0]
    u16_to_cp = {0: 0}
    total = 0
    for index, char in enumerate(text, start=1):
        total += 2 if ord(char) > 0xFFFF else 1
        cp_to_u16.append(total)
        u16_to_cp[total] = index
    return cp_to_u16, u16_to_cp


def utf16_slice(text: str, start: int, end: int) -> str:
    if start < 0 or end < start or end > utf16_len(text):
        raise MweError("UTF-16 range out of bounds")
    _, u16_to_cp = _utf16_tables(text)
    if start not in u16_to_cp or end not in u16_to_cp:
        raise MweError("UTF-16 range splits a surrogate pair")
    return text[u16_to_cp[start] : u16_to_cp[end]]


@dataclass(frozen=True)
class SourceToken:
    index: int
    surface: str
    normalized: str
    start_utf16: int
    end_utf16: int
    lexical: bool


def tokenize(text: str) -> list[SourceToken]:
    cp_to_u16, _ = _utf16_tables(text)
    tokens = []
    for index, match in enumerate(TOKEN_RE.finditer(text)):
        surface = match.group(0)
        tokens.append(
            SourceToken(
                index=index,
                surface=surface,
                normalized=normalize_token(surface),
                start_utf16=cp_to_u16[match.start()],
                end_utf16=cp_to_u16[match.end()],
                lexical=is_lexical(surface),
            )
        )
    return tokens


def check_span(text: str, span: Any, label: str) -> None:
    if not isinstance(span, dict):
        raise MweError(f"{label}: span is not an object")
    if set(span) != {"surface", "start_utf16", "end_utf16"}:
        raise MweError(f"{label}: span keys")
    surface = span["surface"]
    start = span["start_utf16"]
    end = span["end_utf16"]
    if not isinstance(surface, str) or not surface:
        raise MweError(f"{label}: empty surface")
    if not isinstance(start, int) or not isinstance(end, int):
        raise MweError(f"{label}: non-integer offsets")
    if start < 0 or end <= start:
        raise MweError(f"{label}: invalid range")
    if utf16_slice(text, start, end) != surface:
        raise MweError(f"{label}: UTF-16 slice mismatch")
    mapping = _utf16_tables(text)[1]
    start_cp = mapping[start]
    end_cp = mapping[end]
    if surface and unicodedata.category(surface[0]) in COMBINING:
        raise MweError(f"{label}: starts with combining mark")
    if start_cp > 0 and unicodedata.category(text[start_cp - 1]) in COMBINING:
        raise MweError(f"{label}: starts inside combining sequence")
    if end_cp < len(text) and unicodedata.category(text[end_cp]) in COMBINING:
        raise MweError(f"{label}: ends inside combining sequence")


def load_tap_only(input_path) -> tuple[list[dict[str, Any]], dict[str, Any]]:
    from pathlib import Path

    path = Path(input_path)
    data = path.read_bytes()
    if sha256_bytes(data) != INPUT_SHA256:
        raise MweError("A2 input SHA-256 changed")
    lines = data.split(b"\n")
    if lines and lines[-1] == b"":
        lines = lines[:-1]
    if len(lines) != EXPECTED_TOTAL:
        raise MweError(f"input lines {len(lines)} != {EXPECTED_TOTAL}")
    projection = []
    for line in lines:
        if b'"input_mode":"tap_only"' not in line:
            continue
        row = json.loads(line.decode("utf-8"))
        # Retain only the frozen model-visible fields. given_span is null for
        # tap_only records and is never copied.
        projection.append(
            {
                "case_id": row["case_id"],
                "sentence": row["sentence"],
                "tap": {
                    "surface": row["tap"]["surface"],
                    "start_utf16": row["tap"]["start_utf16"],
                    "end_utf16": row["tap"]["end_utf16"],
                },
            }
        )
    if len(projection) != EXPECTED_TAP_ONLY:
        raise MweError(f"tap-only records {len(projection)} != {EXPECTED_TAP_ONLY}")
    if [row["case_id"] for row in projection] != sorted(row["case_id"] for row in projection):
        raise MweError("tap-only case order changed")
    for row in projection:
        check_span(row["sentence"], row["tap"], row["case_id"])
    payload = b"".join(canonical_json(row) + b"\n" for row in projection)
    return projection, {
        "sha256": sha256_bytes(payload),
        "bytes": len(payload),
        "records": len(projection),
        "source_sha256": INPUT_SHA256,
    }


def tap_token_indices(tokens: list[SourceToken], tap: dict[str, Any]) -> tuple[int, int]:
    overlapping = [
        token.index
        for token in tokens
        if token.start_utf16 < tap["end_utf16"] and token.end_utf16 > tap["start_utf16"]
    ]
    if not overlapping:
        raise MweError("tap overlaps no source token")
    return min(overlapping), max(overlapping)


def candidate_record(
    sentence: str,
    tokens: list[SourceToken],
    start_index: int,
    end_index: int,
    entries: list[dict[str, Any]],
) -> dict[str, Any]:
    start = tokens[start_index].start_utf16
    end = tokens[end_index].end_utf16
    surface = utf16_slice(sentence, start, end)
    lexical_count = sum(1 for token in tokens[start_index : end_index + 1] if token.lexical)
    unique_entries = {}
    for entry in entries:
        unique_entries[entry["entry_id"]] = entry
    return {
        "surface": surface,
        "start_utf16": start,
        "end_utf16": end,
        "start_token_index": start_index,
        "end_token_index": end_index,
        "lexical_token_count": lexical_count,
        "normalized_tokens": [token.normalized for token in tokens[start_index : end_index + 1]],
        "entries": [unique_entries[key] for key in sorted(unique_entries)],
    }


class TrieNode:
    __slots__ = ("children", "entries")

    def __init__(self) -> None:
        self.children: dict[str, TrieNode] = {}
        self.entries: list[dict[str, Any]] = []


class InventoryIndex:
    def __init__(self, entries: list[dict[str, Any]], sequences: list[dict[str, Any]]) -> None:
        self.entries = {entry["entry_id"]: entry for entry in entries}
        self.root = TrieNode()
        self.max_tokens = 0
        self.node_count = 1
        self.edge_count = 0
        for sequence in sequences:
            tokens = sequence["tokens"]
            entries_for = [self.entries[entry_id] for entry_id in sequence["entry_ids"]]
            node = self.root
            for token in tokens:
                child = node.children.get(token)
                if child is None:
                    child = TrieNode()
                    node.children[token] = child
                    self.node_count += 1
                    self.edge_count += 1
                node = child
            node.entries.extend(entries_for)
            self.max_tokens = max(self.max_tokens, len(tokens))
        self.sequence_map = {
            "\x1f".join(sequence["tokens"]): [self.entries[entry_id] for entry_id in sequence["entry_ids"]]
            for sequence in sequences
        }

    def generate(self, sentence: str, tokens: list[SourceToken], tap_start: int, tap_end: int) -> list[dict[str, Any]]:
        candidates: dict[tuple[int, int], list[dict[str, Any]]] = {}
        for start in range(0, tap_start + 1):
            node = self.root
            for end in range(start, len(tokens)):
                node = node.children.get(tokens[end].normalized)
                if node is None:
                    break
                if node.entries and start <= tap_start and end >= tap_end:
                    candidates.setdefault((start, end), []).extend(node.entries)
        return [
            candidate_record(sentence, tokens, start, end, entries)
            for (start, end), entries in sorted(candidates.items())
        ]

    def exhaustive(self, sentence: str, tokens: list[SourceToken], tap_start: int, tap_end: int) -> list[dict[str, Any]]:
        candidates: dict[tuple[int, int], list[dict[str, Any]]] = {}
        for start in range(0, tap_start + 1):
            for end in range(start, min(len(tokens), start + self.max_tokens)):
                key = "\x1f".join(token.normalized for token in tokens[start : end + 1])
                entries = self.sequence_map.get(key)
                if entries and start <= tap_start and end >= tap_end:
                    candidates.setdefault((start, end), []).extend(entries)
        return [
            candidate_record(sentence, tokens, start, end, entries)
            for (start, end), entries in sorted(candidates.items())
        ]


def load_inventory(path) -> tuple[list[dict[str, Any]], list[dict[str, Any]]]:
    import pathlib

    data = json.loads(pathlib.Path(path).read_text(encoding="utf-8"))
    if data.get("schema_version") != "mwe-source-inventory-v1":
        raise MweError("unexpected inventory schema")
    return data["entries"], data["sequences"]


def candidate_status(candidates: list[dict[str, Any]]) -> str:
    if not candidates:
        return "NO_CANDIDATE"
    spans = {(item["start_utf16"], item["end_utf16"]) for item in candidates}
    return "UNIQUE" if len(spans) == 1 else "MULTIPLE"


def select_unique(candidates: list[dict[str, Any]], tap: dict[str, Any]) -> dict[str, Any]:
    spans = {(item["start_utf16"], item["end_utf16"]): item for item in candidates}
    if not spans:
        return {"status": "TAP_ONLY", "selected_span": tap, "selected_is_tap": True}
    if len(spans) == 1:
        item = next(iter(spans.values()))
        return {"status": "EXPRESSION_SELECTED", "selected_span": {"surface": item["surface"], "start_utf16": item["start_utf16"], "end_utf16": item["end_utf16"]}, "selected_is_tap": False}
    return {"status": "AMBIGUOUS", "selected_span": tap, "selected_is_tap": True}


def select_longest(candidates: list[dict[str, Any]], tap: dict[str, Any]) -> dict[str, Any]:
    if not candidates:
        return {"status": "TAP_ONLY", "selected_span": tap, "selected_is_tap": True}
    maximum = max(item["lexical_token_count"] for item in candidates)
    top = [item for item in candidates if item["lexical_token_count"] == maximum]
    spans = {(item["start_utf16"], item["end_utf16"]) for item in top}
    if len(spans) == 1:
        item = top[0]
        return {"status": "EXPRESSION_SELECTED", "selected_span": {"surface": item["surface"], "start_utf16": item["start_utf16"], "end_utf16": item["end_utf16"]}, "selected_is_tap": False}
    return {"status": "AMBIGUOUS", "selected_span": tap, "selected_is_tap": True}
