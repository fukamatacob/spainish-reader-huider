#!/usr/bin/env python3
"""CoNLL-U parsing and deterministic generalization-selection primitives."""

from __future__ import annotations

import hashlib
import json
import unicodedata
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any, Iterable

VERSION = "reader-huider-generalization-v1"
DATASET = "lexical-eval-generalization-v1"
SCHEMA_VERSION = "lexical-eval-generalization-input-v1"
META_SCHEMA_VERSION = "lexical-eval-generalization-metadata-v1"
SPLITS = ("train", "dev", "test")
STRATA = (
    "NOUN",
    "ADJ",
    "VERB_FIN_IND",
    "VERB_FIN_OTHER",
    "VERB_NONFIN_NO_CLITIC",
    "VERB_ATTACHED_CLITIC",
    "PRON_OBJECT_REFLEXIVE",
    "ADV_FUNCTION",
)
STRATUM_LABELS = {
    "NOUN": "Common nouns (UPOS NOUN)",
    "ADJ": "Adjectives (UPOS ADJ)",
    "VERB_FIN_IND": "Finite indicative verbs",
    "VERB_FIN_OTHER": "Other finite verbs (Mood other than Ind)",
    "VERB_NONFIN_NO_CLITIC": "Non-finite verbs without attached clitics",
    "VERB_ATTACHED_CLITIC": "Orthographic verb forms with attached clitics",
    "PRON_OBJECT_REFLEXIVE": "Separate unstressed object/reflexive pronouns",
    "ADV_FUNCTION": "Adverbs and function words (5 ADV + 5 ADP/SCONJ/CCONJ/DET)",
}
FIXED_PREFIX = VERSION
COMBINING_CATEGORIES = {"Mn", "Mc", "Me"}
PRONOUN_INVENTORY = frozenset(
    {"me", "te", "se", "lo", "la", "los", "las", "le", "les", "nos", "os"}
)


class InputError(ValueError):
    """Invalid source or selection input."""


@dataclass
class Token:
    id: str
    form: str
    lemma: str
    upos: str
    xpos: str
    feats: dict[str, str]
    head: str
    deprel: str
    deps: str
    misc: dict[str, str]
    line_no: int
    int_id: int | None
    mwt_id: str | None = None
    surface_index: int | None = None


@dataclass
class MultiwordToken:
    id: str
    form: str
    misc: dict[str, str]
    line_no: int
    start: int
    end: int
    surface_index: int | None = None


@dataclass
class SurfaceToken:
    index: int
    token_id: str
    form: str
    start_cp: int
    end_cp: int
    start_utf16: int
    end_utf16: int
    space_after: bool
    syntactic_ids: list[str]
    is_mwt: bool


@dataclass
class Sentence:
    split: str
    source_file: str
    sent_id: str
    text: str
    comments: list[str]
    tokens: list[Token]
    mwts: list[MultiwordToken]
    surface_tokens: list[SurfaceToken]
    line_start: int
    line_end: int
    source_index: int | None = None
    token_by_id: dict[str, Token] = field(default_factory=dict)

    def __post_init__(self) -> None:
        self.token_by_id = {token.id: token for token in self.tokens}


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sha256_text(text: str) -> str:
    return sha256_bytes(text.encode("utf-8"))


def canonical_json(value: Any) -> bytes:
    return json.dumps(
        value, ensure_ascii=False, sort_keys=True, separators=(",", ":")
    ).encode("utf-8")


def read_jsonl(path: Path) -> list[dict[str, Any]]:
    data = path.read_bytes()
    if not data.endswith(b"\n"):
        raise InputError(f"{path}: file does not end with a newline")
    lines = data.split(b"\n")[:-1]
    if any(not line for line in lines):
        raise InputError(f"{path}: empty JSONL line")
    return [json.loads(line.decode("utf-8")) for line in lines]


def parse_features(raw: str) -> dict[str, str]:
    if raw in ("_", ""):
        return {}
    result: dict[str, str] = {}
    for item in raw.split("|"):
        if "=" not in item:
            raise InputError(f"malformed feature: {item!r}")
        key, value = item.split("=", 1)
        result[key] = value
    return result


def parse_misc(raw: str) -> dict[str, str]:
    if raw in ("_", ""):
        return {}
    result: dict[str, str] = {}
    for item in raw.split("|"):
        if "=" in item:
            key, value = item.split("=", 1)
            result[key] = value
        else:
            result[item] = ""
    return result


def _utf16_tables(text: str) -> tuple[list[int], dict[int, int]]:
    cp_to_u16 = [0]
    u16_to_cp: dict[int, int] = {0: 0}
    total = 0
    for index, char in enumerate(text, start=1):
        total += 2 if ord(char) > 0xFFFF else 1
        cp_to_u16.append(total)
        u16_to_cp[total] = index
    return cp_to_u16, u16_to_cp


def utf16_slice(text: str, start: int, end: int) -> str:
    if start < 0 or end < start or end > len(text.encode("utf-16-le")) // 2:
        raise InputError(f"UTF-16 range [{start},{end}) out of bounds")
    _, u16_to_cp = _utf16_tables(text)
    if start not in u16_to_cp or end not in u16_to_cp:
        raise InputError(f"UTF-16 range [{start},{end}) splits a surrogate pair")
    return text[u16_to_cp[start] : u16_to_cp[end]]


def _parse_sentence(
    split: str,
    source_file: str,
    lines: list[str],
    line_start: int,
    line_end: int,
) -> Sentence:
    comments: list[str] = []
    tokens: list[Token] = []
    mwts: list[MultiwordToken] = []
    sent_id = None
    text = None
    for offset, line in enumerate(lines):
        line_no = line_start + offset
        if line.startswith("#"):
            comments.append(line)
            if line.startswith("# sent_id = "):
                sent_id = line[len("# sent_id = ") :]
            elif line.startswith("# text = "):
                text = line[len("# text = ") :]
            continue
        columns = line.split("\t")
        if len(columns) != 10:
            raise InputError(f"{source_file}:{line_no}: expected 10 columns")
        raw = dict(
            zip(
                ("id", "form", "lemma", "upos", "xpos", "feats", "head", "deprel", "deps", "misc"),
                columns,
            )
        )
        if "-" in raw["id"]:
            start, end = (int(part) for part in raw["id"].split("-", 1))
            mwts.append(
                MultiwordToken(
                    id=raw["id"],
                    form=raw["form"],
                    misc=parse_misc(raw["misc"]),
                    line_no=line_no,
                    start=start,
                    end=end,
                )
            )
        elif "." in raw["id"]:
            continue  # empty nodes are not present in this treebank
        else:
            tokens.append(
                Token(
                    id=raw["id"],
                    form=raw["form"],
                    lemma=raw["lemma"],
                    upos=raw["upos"],
                    xpos=raw["xpos"],
                    feats=parse_features(raw["feats"]),
                    head=raw["head"],
                    deprel=raw["deprel"],
                    deps=raw["deps"],
                    misc=parse_misc(raw["misc"]),
                    line_no=line_no,
                    int_id=int(raw["id"]),
                )
            )
    if not sent_id:
        raise InputError(f"{source_file}:{line_start}: missing # sent_id")
    if text is None:
        raise InputError(f"{source_file}:{line_start}: missing # text")
    if not tokens:
        raise InputError(f"{source_file}:{line_start}: no tokens")

    token_by_int: dict[int, Token] = {}
    for token in tokens:
        if token.int_id in token_by_int:
            raise InputError(f"{source_file}:{line_start}: duplicate token ID {token.int_id}")
        token_by_int[token.int_id] = token

    # Attach syntactic words to multiword ranges.
    for mwt in mwts:
        expected = list(range(mwt.start, mwt.end + 1))
        present = [token_by_int.get(number) for number in expected]
        if any(token is None for token in present):
            raise InputError(f"{source_file}:{line_start}: incomplete MWT {mwt.id}")
        for token in present:
            if token.mwt_id is not None:
                raise InputError(f"{source_file}:{line_start}: overlapping MWT {mwt.id}")
            token.mwt_id = mwt.id

    # Orthographic surface order: MWT lines and standalone integer tokens.
    surface_specs: list[tuple[int, str, str, list[str], bool]] = []
    for mwt in mwts:
        syntactic = [token_by_int[number] for number in range(mwt.start, mwt.end + 1)]
        space_after = mwt.misc.get("SpaceAfter")
        if space_after is None:
            space_after = syntactic[-1].misc.get("SpaceAfter")
        surface_specs.append(
            (
                mwt.start,
                mwt.id,
                mwt.form,
                [token.id for token in syntactic],
                space_after != "No",
            )
        )
    for token in tokens:
        if token.mwt_id is not None:
            continue
        surface_specs.append(
            (
                token.int_id,
                token.id,
                token.form,
                [token.id],
                token.misc.get("SpaceAfter") != "No",
            )
        )
    surface_specs.sort(key=lambda item: item[0])
    if len(surface_specs) != len(set(item[0] for item in surface_specs)):
        raise InputError(f"{source_file}:{line_start}: duplicate surface start")

    cp_to_u16, _ = _utf16_tables(text)
    surface_tokens: list[SurfaceToken] = []
    cursor = 0
    previous_space_after = True
    for index, (_, token_id, form, syntactic_ids, space_after) in enumerate(surface_specs):
        if index > 0:
            if previous_space_after:
                if cursor >= len(text) or not text[cursor].isspace():
                    raise InputError(
                        f"{source_file}:{line_start}: missing whitespace before {form!r}"
                    )
                while cursor < len(text) and text[cursor].isspace():
                    cursor += 1
            else:
                if cursor < len(text) and text[cursor].isspace():
                    raise InputError(
                        f"{source_file}:{line_start}: unexpected whitespace before {form!r}"
                    )
        if not text.startswith(form, cursor):
            raise InputError(
                f"{source_file}:{line_start}: surface {form!r} not found at {cursor}"
            )
        start_cp = cursor
        end_cp = cursor + len(form)
        if form and unicodedata.category(form[0]) in COMBINING_CATEGORIES:
            raise InputError(
                f"{source_file}:{line_start}: token starts with combining mark {form!r}"
            )
        surface_tokens.append(
            SurfaceToken(
                index=index,
                token_id=token_id,
                form=form,
                start_cp=start_cp,
                end_cp=end_cp,
                start_utf16=cp_to_u16[start_cp],
                end_utf16=cp_to_u16[end_cp],
                space_after=space_after,
                syntactic_ids=syntactic_ids,
                is_mwt="-" in token_id,
            )
        )
        cursor = end_cp
        previous_space_after = space_after
    if cursor != len(text):
        raise InputError(f"{source_file}:{line_start}: trailing text after last token")

    # Assign surface indices to syntactic tokens and MWT records.
    surface_by_token_id = {surface.token_id: surface for surface in surface_tokens}
    for surface in surface_tokens:
        for token_id in surface.syntactic_ids:
            token_by_int[int(token_id)].surface_index = surface.index
    for mwt in mwts:
        mwt.surface_index = surface_by_token_id[mwt.id].index

    return Sentence(
        split=split,
        source_file=source_file,
        sent_id=sent_id,
        text=text,
        comments=comments,
        tokens=tokens,
        mwts=mwts,
        surface_tokens=surface_tokens,
        line_start=line_start,
        line_end=line_end,
    )


def parse_conllu(path: Path, split: str) -> list[Sentence]:
    lines = path.read_text(encoding="utf-8").splitlines()
    sentences: list[Sentence] = []
    current: list[str] = []
    start = 1
    for line_number, line in enumerate(lines, start=1):
        if line.strip() == "":
            if current:
                sentences.append(
                    _parse_sentence(split, path.name, current, start, line_number - 1)
                )
                current = []
            start = line_number + 1
        else:
            if not current:
                start = line_number
            current.append(line)
    if current:
        sentences.append(_parse_sentence(split, path.name, current, start, len(lines)))
    return sentences


def normalize_lemma(lemma: str) -> str:
    return unicodedata.normalize("NFC", lemma.strip()).casefold()


def pronoun_surface_key(surface: str) -> str:
    return unicodedata.normalize("NFC", surface).casefold()


def normalize_surface(text: str) -> str:
    normalized = unicodedata.normalize("NFC", text.strip()).casefold()
    return " ".join(normalized.split())


def candidate_hash(split: str, sent_id: str, token_id: str) -> str:
    payload = [FIXED_PREFIX, split, sent_id, token_id]
    return sha256_bytes(
        json.dumps(payload, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
    )


def is_lexical(surface: str) -> bool:
    return any(
        unicodedata.category(char)[0] in {"L", "N"}
        or unicodedata.category(char) in COMBINING_CATEGORIES
        for char in surface
    )


def max_under_cap(counts: dict[str, int], cap: int) -> int:
    return sum(min(cap, count) for count in counts.values())


def sentence_span(sentence: Sentence, surface_tokens: Iterable[SurfaceToken]) -> dict[str, Any]:
    ordered = sorted(surface_tokens, key=lambda token: token.index)
    if not ordered:
        raise InputError("empty span")
    return {
        "surface": sentence.text[ordered[0].start_cp : ordered[-1].end_cp],
        "start_utf16": ordered[0].start_utf16,
        "end_utf16": ordered[-1].end_utf16,
    }


@dataclass
class FixedExpression:
    sentence: Sentence
    token_ids: list[int]
    surface_tokens: list[SurfaceToken]
    head_token_id: int
    surface: str
    start_utf16: int
    end_utf16: int
    normalized_surface: str


def fixed_expressions(sentence: Sentence) -> list[FixedExpression]:
    parent: dict[int, int] = {token.int_id: token.int_id for token in sentence.tokens}

    def find(item: int) -> int:
        while parent[item] != item:
            parent[item] = parent[parent[item]]
            item = parent[item]
        return item

    def union(left: int, right: int) -> None:
        left_root, right_root = find(left), find(right)
        if left_root != right_root:
            parent[right_root] = left_root

    fixed_edges: list[tuple[int, int]] = []
    for token in sentence.tokens:
        if token.deprel == "fixed":
            if token.head in ("0", "_") or not token.head.isdigit():
                raise InputError(f"{sentence.source_file}:{token.line_no}: fixed without head")
            fixed_edges.append((int(token.head), token.int_id))
    if not fixed_edges:
        return []
    for head, dependent in fixed_edges:
        if head not in parent or dependent not in parent:
            raise InputError(f"{sentence.source_file}: fixed edge outside sentence")
        union(head, dependent)

    # Include full component membership, including intermediate fixed tokens.
    components: dict[int, set[int]] = {}
    for token in sentence.tokens:
        components.setdefault(find(token.int_id), set()).add(token.int_id)

    expressions: list[FixedExpression] = []
    fixed_child_ids = {dependent for _, dependent in fixed_edges}
    for root, component in components.items():
        if len(component) < 2:
            continue
        if not any(dependent in component for _, dependent in fixed_edges):
            continue
        top_heads = [token_id for token_id in component if token_id not in fixed_child_ids]
        if len(top_heads) != 1:
            continue
        head_id = top_heads[0]
        member_tokens = [sentence.token_by_id[str(token_id)] for token_id in sorted(component)]
        raw_surface_indices = [token.surface_index for token in member_tokens]
        if any(index is None for index in raw_surface_indices):
            continue
        surface_indices = sorted(set(raw_surface_indices))
        if len(surface_indices) != surface_indices[-1] - surface_indices[0] + 1:
            continue
        span_surfaces = sentence.surface_tokens[surface_indices[0] : surface_indices[-1] + 1]
        if any(surface.index not in surface_indices for surface in span_surfaces):
            continue
        # A surface word inside the expression must be fully accounted for.
        complete = True
        for surface in span_surfaces:
            if not set(surface.syntactic_ids).issubset({str(token_id) for token_id in component}):
                complete = False
                break
        if not complete:
            continue
        if not (2 <= len(span_surfaces) <= 5):
            continue
        head_token = sentence.token_by_id[str(head_id)]
        if head_token.surface_index not in surface_indices:
            continue
        span = sentence_span(sentence, span_surfaces)
        expressions.append(
            FixedExpression(
                sentence=sentence,
                token_ids=sorted(component),
                surface_tokens=span_surfaces,
                head_token_id=head_id,
                surface=span["surface"],
                start_utf16=span["start_utf16"],
                end_utf16=span["end_utf16"],
                normalized_surface=normalize_surface(span["surface"]),
            )
        )
    return expressions


def mwt_has_verb_and_clitic(sentence: Sentence, surface: SurfaceToken) -> bool:
    if not surface.is_mwt:
        return False
    tokens = [sentence.token_by_id[token_id] for token_id in surface.syntactic_ids]
    has_verb = any(token.upos == "VERB" for token in tokens)
    has_clitic = any(
        token.upos == "PRON"
        and (
            "Acc" in token.feats.get("Case", "").split(",")
            or "Dat" in token.feats.get("Case", "").split(",")
            or token.feats.get("Reflex") == "Yes"
        )
        for token in tokens
    )
    return has_verb and has_clitic


def pronoun_is_object_or_reflexive(token: Token) -> bool:
    if token.upos != "PRON":
        return False
    cases = set(token.feats.get("Case", "").split(",")) if token.feats.get("Case") else set()
    reflexive = token.feats.get("Reflex") == "Yes"
    if not (reflexive or "Acc" in cases or "Dat" in cases):
        return False
    if token.deprel in {"obj", "iobj", "obl:arg"}:
        return True
    return token.deprel.startswith("expl")


def standalone_clitic_inventory(token: Token) -> bool:
    if token.mwt_id is not None:
        return False
    return pronoun_surface_key(token.form) in PRONOUN_INVENTORY


def all_fixed_token_ids(sentence: Sentence) -> set[int]:
    """All syntactic endpoints of every annotated fixed edge, not only MWE candidates."""
    result: set[int] = set()
    for token in sentence.tokens:
        if token.deprel == "fixed":
            if token.head in ("0", "_") or not token.head.isdigit():
                raise InputError(f"{sentence.source_file}:{token.line_no}: fixed without head")
            result.add(int(token.head))
            result.add(token.int_id)
    return result


def token_is_foreign(token: Token) -> bool:
    return token.feats.get("Foreign") == "Yes"


def surface_has_foreign(sentence: Sentence, surface: SurfaceToken) -> bool:
    return any(token_is_foreign(sentence.token_by_id[token_id]) for token_id in surface.syntactic_ids)


def tokens_have_foreign(tokens: Iterable[Token]) -> bool:
    return any(token_is_foreign(token) for token in tokens)


def target_lemma(sentence: Sentence, surface: SurfaceToken) -> str:
    if not surface.is_mwt:
        return normalize_lemma(sentence.token_by_id[surface.syntactic_ids[0]].lemma)
    verbs = [
        sentence.token_by_id[token_id]
        for token_id in surface.syntactic_ids
        if sentence.token_by_id[token_id].upos == "VERB"
    ]
    if not verbs:
        raise InputError("attached-clitic MWT without VERB")
    return normalize_lemma(verbs[0].lemma)


def fixed_token_ids_for_sentence(sentence: Sentence) -> set[int]:
    result: set[int] = set()
    for expression in fixed_expressions(sentence):
        result.update(expression.token_ids)
    return result
