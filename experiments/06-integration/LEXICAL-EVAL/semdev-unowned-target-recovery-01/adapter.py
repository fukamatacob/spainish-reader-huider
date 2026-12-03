#!/usr/bin/env python3
"""Frozen saved-vector adapter for SEMDEV-UNOWNED-TARGET-RECOVERY-01.

One fixed candidate, no variants: recover globally unowned lexical target words
by reverse cosine agreement over the saved mBERT post-slice vectors, at fixed
MT, fixed tokenization, fixed maps and the unchanged extractor.

This module never loads a model and never runs inference. It operates only on
records already produced by the accepted #104 runner.
"""

from __future__ import annotations

import hashlib
import json
import sys
from pathlib import Path
from typing import Any, Iterable, Mapping, Sequence

import numpy as np
from sklearn.metrics.pairwise import cosine_similarity

EXPERIMENT_DIR = Path(__file__).resolve().parent
SIMALIGN_DIR = EXPERIMENT_DIR.parent / "simalign-desktop-01"
if str(SIMALIGN_DIR) not in sys.path:
    sys.path.insert(0, str(SIMALIGN_DIR))

import simalign_core as core  # noqa: E402  (path pinned above)

EXTRACTOR_SHA256 = "cae79b3120b5dc0e2490993cb8d633549187f3d057bf90f411046900a548d080"
RECORDS_SHA256 = "bee7e5a5c5f87c709dc119123ce76f2fa5e8a2b4927cf203f0656549cbc01bd9"
INPUT_SHA256 = "bb1750fb5e4eaa8b839fc3ba377a2666b4747f99a416702e3f65c03706f68dd1"
CASE_COUNT = 120
HIDDEN_SIZE = 768

FEED_ARRAYS = ("feed_input_ids", "feed_attention_mask", "feed_token_type_ids")
FLOAT_SLICES = ("source_post_slice", "target_post_slice")
ALL_ARRAYS = FEED_ARRAYS + ("source_pre_slice", "target_pre_slice") + FLOAT_SLICES

REASON_NONPOSITIVE = "NONPOSITIVE_EVIDENCE"
REASON_TIE_ACROSS = "TIE_ACROSS_SOURCE_WORDS"
REASON_SOURCE_NONLEXICAL = "SOURCE_NOT_LEXICAL"
REASON_DIVERGENT = "DIVERGENT_PIECE_OWNERS"

RECORD_FIELDS = {
    "case_id",
    "sentence",
    "sentence_sha256",
    "tap",
    "given_span",
    "input_mode",
    "input_record_sha256",
    "model_input_sha256",
    "method",
    "source_policy",
    "source_selection",
    "mt",
    "alignment",
    "extraction",
}
ALIGNMENT_FIELDS = {
    "source_tokens",
    "target_tokens",
    "selected_source_indices",
    "bpe_groups",
    "bpe_to_word",
    "bpe_inter_pairs",
    "word_inter_pairs",
    "word_inter_pairs_sha256",
    "encoded_word_ids",
    "onnx_session_run_calls",
    "tensors",
}


class EvidenceError(ValueError):
    """The frozen saved evidence cannot be established; fail closed."""


def _assert_extractor_pinned() -> None:
    digest = hashlib.sha256(Path(core.__file__).read_bytes()).hexdigest()
    if digest != EXTRACTOR_SHA256:
        raise RuntimeError(
            "extractor hash mismatch: "
            f"{digest} != {EXTRACTOR_SHA256}; refusing to run"
        )


_assert_extractor_pinned()


def canonical_json(value: Any) -> bytes:
    return json.dumps(
        value, ensure_ascii=False, sort_keys=True, separators=(",", ":"), allow_nan=False
    ).encode("utf-8")


def json_digest(value: Any) -> str:
    return hashlib.sha256(canonical_json(value)).hexdigest()


def pair_digest(value: Any) -> str:
    """Digest used by the frozen #104 runner for word_inter_pairs_sha256."""
    payload = json.dumps(
        value, ensure_ascii=False, sort_keys=True, allow_nan=False
    ).encode("utf-8")
    return hashlib.sha256(payload).hexdigest()


def digest_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def _require(condition: Any, message: str) -> None:
    if not condition:
        raise EvidenceError(message)


def _require_int(value: Any, label: str) -> int:
    _require(type(value) is int, f"{label} must be an integer, got {value!r}")
    return value


def validate_pairs(
    pairs: Iterable[Any], source_count: int, target_count: int, label: str
) -> list[list[int]]:
    """Validate an alignment pair list; negative or out-of-range indices reject."""
    _require_int(source_count, f"{label} source_count")
    _require_int(target_count, f"{label} target_count")
    _require(source_count >= 0 and target_count >= 0, f"{label} negative count")
    normalized: list[list[int]] = []
    for pair in pairs:
        _require(
            isinstance(pair, (list, tuple)) and len(pair) == 2,
            f"{label}: pair is not a 2-item sequence: {pair!r}",
        )
        source = _require_int(pair[0], f"{label} source index")
        target = _require_int(pair[1], f"{label} target index")
        _require(
            0 <= source < source_count,
            f"{label}: source index {source} out of range",
        )
        _require(
            0 <= target < target_count,
            f"{label}: target index {target} out of range",
        )
        normalized.append([source, target])
    return normalized


def flatten_bpe_groups(groups: Any, token_count: int, label: str) -> list[int]:
    """Flatten `[[pieces per word]]` into a BPE-to-word map."""
    _require(isinstance(groups, list), f"{label}: groups must be a list")
    mapping: list[int] = []
    for word_index, pieces in enumerate(groups):
        _require(
            isinstance(pieces, list) and pieces,
            f"{label}: word {word_index} has no BPE piece list",
        )
        for piece in pieces:
            _require(
                isinstance(piece, str) and piece,
                f"{label}: empty or non-string BPE piece at word {word_index}",
            )
            mapping.append(word_index)
    _require(len(mapping) > 0, f"{label}: no BPE pieces")
    _require(
        set(mapping) == set(range(token_count)),
        f"{label}: BPE map does not cover every token",
    )
    return mapping


def verify_tensor_identity(
    tensors: Mapping[str, Any], arrays: Mapping[str, np.ndarray], label: str
) -> None:
    """Recompute persisted array dtype/shape/hash and require exact identity."""
    _require(isinstance(tensors, Mapping), f"{label}: tensors must be an object")
    meta = tensors.get("arrays")
    _require(isinstance(meta, Mapping), f"{label}: tensors.arrays must be an object")
    _require(
        set(meta) == set(ALL_ARRAYS),
        f"{label}: tensor array names differ: {sorted(meta)}",
    )
    _require(
        set(arrays) == set(ALL_ARRAYS),
        f"{label}: loaded array names differ: {sorted(arrays)}",
    )
    for name in ALL_ARRAYS:
        array = arrays[name]
        _require(isinstance(array, np.ndarray), f"{label}: {name} is not an ndarray")
        entry = meta[name]
        _require(isinstance(entry, Mapping), f"{label}: {name} metadata missing")
        _require(
            list(entry.get("shape", [])) == list(array.shape),
            f"{label}: {name} shape {entry.get('shape')} != {array.shape}",
        )
        _require(
            entry.get("dtype") == array.dtype.str,
            f"{label}: {name} dtype {entry.get('dtype')} != {array.dtype.str}",
        )
        _require(
            entry.get("sha256") == hashlib.sha256(array.tobytes()).hexdigest(),
            f"{label}: {name} content hash mismatch",
        )
    for name in FEED_ARRAYS:
        _require(
            arrays[name].dtype.kind == "i",
            f"{label}: {name} must be integer",
        )
    for name in ("source_pre_slice", "target_pre_slice") + FLOAT_SLICES:
        _require(
            arrays[name].dtype == np.float32,
            f"{label}: {name} must be float32",
        )
    for name in FLOAT_SLICES:
        _require(
            np.isfinite(arrays[name]).all(),
            f"{label}: {name} contains non-finite values",
        )
    _require(
        arrays["feed_input_ids"].shape == arrays["feed_attention_mask"].shape
        == arrays["feed_token_type_ids"].shape,
        f"{label}: feed array shapes differ",
    )


def validate_record(
    record: Mapping[str, Any], arrays: Mapping[str, np.ndarray]
) -> dict[str, Any]:
    """Validate one saved #104 record; return derived maps. Fails closed."""
    _require(isinstance(record, Mapping), "record must be an object")
    _require(
        set(record) == RECORD_FIELDS,
        f"unexpected record fields: {sorted(set(record) ^ RECORD_FIELDS)}",
    )
    case_id = record["case_id"]
    _require(isinstance(case_id, str) and case_id, "case_id missing")

    sentence, mt = record["sentence"], record["mt"]
    _require(isinstance(sentence, str) and sentence, f"{case_id}: sentence missing")
    _require(isinstance(mt, Mapping), f"{case_id}: mt must be an object")
    _require(
        set(mt) == {"mt_text", "mt_sha256", "status", "mt_provenance", "probe_line", "probe_line_sha256"},
        f"{case_id}: unexpected mt fields",
    )
    _require(mt["status"] == "OK", f"{case_id}: MT status is not OK")
    _require(
        mt["mt_provenance"] == "bergamot_probe.translation",
        f"{case_id}: unexpected MT provenance",
    )
    _require(
        core.sha256_text(mt["mt_text"]) == mt["mt_sha256"],
        f"{case_id}: MT hash mismatch",
    )
    _require(
        core.sha256_text(sentence) == record["sentence_sha256"],
        f"{case_id}: sentence hash mismatch",
    )
    projection = {
        "case_id": case_id,
        "sentence": sentence,
        "tap": record["tap"],
    }
    _require(
        hashlib.sha256(canonical_json(projection)).hexdigest()
        == record["input_record_sha256"],
        f"{case_id}: input record hash mismatch",
    )
    _require(
        core.model_input_sha256(record) == record["model_input_sha256"],
        f"{case_id}: model input hash mismatch",
    )

    alignment = record["alignment"]
    _require(isinstance(alignment, Mapping), f"{case_id}: alignment missing")
    _require(
        set(alignment) == ALIGNMENT_FIELDS,
        f"{case_id}: unexpected alignment fields: "
        f"{sorted(set(alignment) ^ ALIGNMENT_FIELDS)}",
    )
    source_tokens = alignment["source_tokens"]
    target_tokens = alignment["target_tokens"]
    _require(
        core.tokenize(sentence) == source_tokens,
        f"{case_id}: source tokenization mismatch",
    )
    _require(
        core.tokenize(mt["mt_text"]) == target_tokens,
        f"{case_id}: target tokenization mismatch",
    )
    _require(
        alignment["onnx_session_run_calls"] == 1,
        f"{case_id}: expected exactly one saved ONNX call",
    )

    selection = record["source_selection"]
    _require(isinstance(selection, Mapping), f"{case_id}: source selection missing")
    span = core.parse_source_span(sentence, selection["selected_span"], "selected source")
    recomputed = core.overlapping_source_indices(
        source_tokens, span["start"], span["end"]
    )
    _require(recomputed, f"{case_id}: selected span overlaps no source token")
    _require(
        recomputed == alignment["selected_source_indices"],
        f"{case_id}: selected source indices differ from frozen selection",
    )
    selected = validate_pairs(
        [[index, index] for index in alignment["selected_source_indices"]],
        len(source_tokens),
        len(source_tokens),
        f"{case_id} selected source",
    )
    _require(
        any(core.is_lexical(source_tokens[pair[0]]["surface"]) for pair in selected),
        f"{case_id}: selected source has no lexical token",
    )

    groups = alignment["bpe_groups"]
    _require(
        isinstance(groups, list) and len(groups) == 2,
        f"{case_id}: bpe_groups must hold a source and a target list",
    )
    source_map = flatten_bpe_groups(groups[0], len(source_tokens), f"{case_id} source")
    target_map = flatten_bpe_groups(groups[1], len(target_tokens), f"{case_id} target")
    _require(
        [source_map, target_map] == alignment["bpe_to_word"],
        f"{case_id}: stored BPE-to-word maps differ from bpe_groups",
    )
    feed_width = int(arrays["feed_input_ids"].shape[1])
    for side, mapping in enumerate((source_map, target_map)):
        encoded = alignment["encoded_word_ids"][side]
        _require(
            isinstance(encoded, list) and len(encoded) == feed_width,
            f"{case_id}: encoded_word_ids[{side}] width mismatch",
        )
        _require(
            [value for value in encoded if value is not None] == mapping,
            f"{case_id}: encoded_word_ids[{side}] differs from the BPE map",
        )

    source_post = arrays["source_post_slice"]
    target_post = arrays["target_post_slice"]
    _require(
        source_post.shape == (len(source_map), HIDDEN_SIZE),
        f"{case_id}: source_post_slice shape {source_post.shape}",
    )
    _require(
        target_post.shape == (len(target_map), HIDDEN_SIZE),
        f"{case_id}: target_post_slice shape {target_post.shape}",
    )
    verify_tensor_identity(alignment["tensors"], arrays, case_id)
    _require(
        arrays["feed_input_ids"].shape[0] == 2,
        f"{case_id}: feed batch size is not 2",
    )

    pairs = validate_pairs(
        alignment["word_inter_pairs"],
        len(source_tokens),
        len(target_tokens),
        f"{case_id} word pairs",
    )
    links = validate_pairs(
        alignment["bpe_inter_pairs"],
        len(source_map),
        len(target_map),
        f"{case_id} BPE pairs",
    )
    _require(
        pair_digest(pairs) == alignment["word_inter_pairs_sha256"],
        f"{case_id}: word pair hash mismatch",
    )
    _require(
        record["extraction"]["status"] in {"OK", "ABSTAIN", "ERROR"},
        f"{case_id}: unexpected extraction status",
    )
    return {
        "case_id": case_id,
        "sentence": sentence,
        "mt_text": mt["mt_text"],
        "source_tokens": source_tokens,
        "target_tokens": target_tokens,
        "selected_source_indices": alignment["selected_source_indices"],
        "source_map": source_map,
        "target_map": target_map,
        "source_post": source_post,
        "target_post": target_post,
        "bpe_inter_pairs": links,
        "word_inter_pairs": pairs,
        "recorded_extraction": record["extraction"],
    }


def similarity_matrix(source: np.ndarray, target: np.ndarray) -> np.ndarray:
    """The pinned SimAlign similarity: (cosine_similarity + 1) / 2, distortion 0."""
    _require(
        isinstance(source, np.ndarray) and isinstance(target, np.ndarray),
        "similarity inputs must be ndarrays",
    )
    _require(source.ndim == 2 and target.ndim == 2, "similarity inputs must be 2-D")
    _require(
        source.shape[1] == target.shape[1] == HIDDEN_SIZE,
        f"similarity hidden size must be {HIDDEN_SIZE}",
    )
    sim = (cosine_similarity(source, target) + 1.0) / 2.0
    _require(
        sim.shape == (source.shape[0], target.shape[0]),
        "similarity matrix shape mismatch",
    )
    _require(np.isfinite(sim).all(), "similarity matrix contains non-finite values")
    return sim


def mutual_argmax(
    sim: np.ndarray, source_map: Sequence[int], target_map: Sequence[int]
) -> tuple[list[list[int]], list[list[int]]]:
    """Reproduce the frozen mutual ArgMax BPE links and collapsed word pairs."""
    _require(sim.ndim == 2, "similarity must be 2-D")
    _require(
        sim.shape == (len(source_map), len(target_map)),
        f"similarity shape {sim.shape} does not match maps "
        f"({len(source_map)}, {len(target_map)})",
    )
    _require(np.isfinite(sim).all(), "similarity contains non-finite values")
    _require(len(source_map) > 0 and len(target_map) > 0, "empty alignment side")
    forward = np.eye(sim.shape[1])[sim.argmax(axis=1)]
    backward = np.eye(sim.shape[0])[sim.argmax(axis=0)]
    inter = forward * backward.transpose()
    links = [[int(i), int(j)] for i, j in np.argwhere(inter > 0)]
    pairs = sorted({(source_map[i], target_map[j]) for i, j in links})
    return [[int(source), int(target)] for source, target in pairs], links


def target_pieces(target_map: Sequence[int], target_count: int) -> dict[int, list[int]]:
    """Group target BPE positions by target word, in ascending position order."""
    pieces: dict[int, list[int]] = {}
    for position, word in enumerate(target_map):
        _require_int(word, "target word index")
        _require(
            0 <= word < target_count,
            f"target BPE map index {word} out of range",
        )
        pieces.setdefault(word, []).append(position)
    _require(
        set(pieces) == set(range(target_count)),
        "target BPE map does not cover every target word",
    )
    return pieces


def recover_unowned_targets(
    sim: np.ndarray,
    source_tokens: Sequence[Mapping[str, Any]],
    target_tokens: Sequence[Mapping[str, Any]],
    source_map: Sequence[int],
    target_map: Sequence[int],
    original_pairs: Iterable[Any],
) -> tuple[list[list[int]], list[dict[str, Any]]]:
    """One deterministic pass: add missing edges for globally unowned targets.

    A target word is eligible only when it has no incoming original word pair and
    is lexical. Every one of its BPE pieces must have a finite, strictly positive
    maximum over all source BPE pieces, all tied maximizing source positions must
    project to one lexical source word, and every piece must agree on that word.
    Existing edges are never reassigned and no chains are followed.
    """
    pairs = validate_pairs(
        original_pairs, len(source_tokens), len(target_tokens), "original pairs"
    )
    _require(
        sim.shape == (len(source_map), len(target_map)),
        f"similarity shape {sim.shape} does not match maps "
        f"({len(source_map)}, {len(target_map)})",
    )
    _require(np.isfinite(sim).all(), "similarity contains non-finite values")
    pieces = target_pieces(target_map, len(target_tokens))
    owned = {target for _, target in pairs}

    added: list[list[int]] = []
    audit: list[dict[str, Any]] = []
    for target_word in range(len(target_tokens)):
        if target_word in owned:
            continue
        if not core.is_lexical(target_tokens[target_word]["surface"]):
            # Punctuation can never acquire a new source owner.
            continue
        owners: set[int] = set()
        piece_rows: list[dict[str, Any]] = []
        reason: str | None = None
        for position in pieces[target_word]:
            column = sim[:, position]
            maximum = float(column.max())
            row = {
                "target_piece": position,
                "max_cosine": maximum,
                "tie_source_pieces": [],
                "tie_source_words": [],
            }
            if not np.isfinite(maximum) or maximum <= 0.0:
                row["status"] = REASON_NONPOSITIVE
                piece_rows.append(row)
                reason = REASON_NONPOSITIVE
                break
            ties = [int(index) for index in np.flatnonzero(column == maximum)]
            words = sorted({int(source_map[index]) for index in ties})
            row["tie_source_pieces"] = ties
            row["tie_source_words"] = words
            piece_rows.append(row)
            if len(words) != 1:
                reason = REASON_TIE_ACROSS
                break
            owner = words[0]
            if not core.is_lexical(source_tokens[owner]["surface"]):
                reason = REASON_SOURCE_NONLEXICAL
                break
            owners.add(owner)
        if reason is None and len(owners) != 1:
            reason = REASON_DIVERGENT
        if reason is not None:
            audit.append(
                {
                    "target_word": target_word,
                    "status": "REJECTED",
                    "reason": reason,
                    "pieces": piece_rows,
                }
            )
            continue
        owner = next(iter(owners))
        added.append([owner, target_word])
        audit.append(
            {
                "target_word": target_word,
                "status": "ADDED",
                "source_word": owner,
                "pieces": piece_rows,
            }
        )
    return added, audit


def candidate_pairs(
    original_pairs: Iterable[Any], added: Iterable[Any]
) -> list[list[int]]:
    """Union of original and recovered pairs, sorted, originals preserved."""
    merged = {(int(source), int(target)) for source, target in original_pairs}
    for source, target in added:
        merged.add((int(source), int(target)))
    return [[source, target] for source, target in sorted(merged)]


def extract(
    target_text: str,
    target_tokens: Sequence[Mapping[str, Any]],
    pairs: Iterable[Any],
    source_count: int,
    selected_source_indices: Iterable[int],
) -> dict[str, Any]:
    """Call the unchanged frozen extractor and attach the designated primary."""
    result = core.extract_target_span(
        target_text, list(target_tokens), pairs, source_count, selected_source_indices
    )
    primary = None
    if result["status"] == "OK":
        span = result["target_span"]
        primary = span["surface"]
        _require(
            core.utf16_slice(target_text, span["start"], span["end"]) == primary,
            "extracted span failed its UTF-16 round trip",
        )
        _require(
            bool(primary.strip()) and core.is_lexical(primary),
            "extracted primary is empty or non-lexical",
        )
    result["primary_translation"] = primary
    return result


def case_ids(records: Sequence[Mapping[str, Any]]) -> list[str]:
    ids = [record["case_id"] for record in records]
    _require(len(set(ids)) == len(ids), "duplicate case IDs")
    _require(len(ids) == CASE_COUNT, f"expected {CASE_COUNT} cases, got {len(ids)}")
    return ids


def input_aggregate_sha256(records: Sequence[Mapping[str, Any]]) -> str:
    payload = b"".join(
        canonical_json(
            {
                "case_id": record["case_id"],
                "sentence": record["sentence"],
                "tap": record["tap"],
            }
        )
        + b"\n"
        for record in records
    )
    return digest_bytes(payload)
