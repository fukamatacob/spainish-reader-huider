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
import importlib.util
import json
import sys
from pathlib import Path
from types import ModuleType
from typing import Any, Iterable, Mapping, Sequence

import numpy as np
from sklearn.metrics.pairwise import cosine_similarity

EXPERIMENT_DIR = Path(__file__).resolve().parent
SIMALIGN_DIR = EXPERIMENT_DIR.parent / "simalign-desktop-01"
EXTRACTOR_PATH = SIMALIGN_DIR / "simalign_core.py"
# A private module name keeps this verified load from colliding with the #104
# runner's own pinned import of the same source file.
EXTRACTOR_MODULE_NAME = "simalign_core_verified_by_adapter"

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


def _require(condition: Any, message: str) -> None:
    if not condition:
        raise EvidenceError(message)


def _require_int(value: Any, label: str) -> int:
    _require(type(value) is int, f"{label} must be an integer, got {value!r}")
    return value


def _assert_extractor_pinned(path: Path = EXTRACTOR_PATH) -> bytes:
    """Verify the approved extractor source bytes before any execution.

    Returns the verified bytes. The production loader accepts only the exact
    designated canonical source path; a same-hash copy elsewhere is rejected
    before its bytes can be compiled or executed. Uses the same verified-source
    loading pattern as the accepted #104 runner: a preloaded module is rejected,
    the file identity is checked by exact path and SHA-256, and the bytes are
    compiled directly so neither import-path resolution nor a bytecode cache can
    substitute a module.
    """
    _require(
        path == EXTRACTOR_PATH,
        f"extractor path {path} is not the designated source {EXTRACTOR_PATH}",
    )
    _require(
        path.is_file(),
        f"extractor source missing at {path}",
    )
    try:
        resolved = path.resolve(strict=True)
    except OSError as error:  # pragma: no cover - defensive
        raise EvidenceError(f"extractor path cannot be resolved: {error}") from error
    _require(
        resolved == path,
        f"extractor path is not canonical: {resolved} != {path}",
    )
    data = resolved.read_bytes()
    digest = hashlib.sha256(data).hexdigest()
    _require(
        digest == EXTRACTOR_SHA256,
        f"extractor hash mismatch: {digest} != {EXTRACTOR_SHA256}; refusing to run",
    )
    return data


def load_extractor(
    path: Path = EXTRACTOR_PATH, name: str = EXTRACTOR_MODULE_NAME
) -> ModuleType:
    """Load the pinned extractor from the designated source only.

    ``path`` exists for an explicit origin assertion; any value other than the
    canonical ``EXTRACTOR_PATH`` is rejected before the file is read or executed.
    """
    data = _assert_extractor_pinned(path)
    existing = sys.modules.get(name)
    if existing is not None:
        origin = getattr(existing, "__file__", None)
        raise EvidenceError(
            f"{name}: module already imported before verification"
            + (f" (origin {origin})" if origin else "")
        )
    spec = importlib.util.spec_from_file_location(name, path)
    if spec is None or spec.loader is None:
        raise EvidenceError(f"{name}: cannot build a loader for {path}")
    module = importlib.util.module_from_spec(spec)
    sys.modules[name] = module
    try:
        exec(compile(data, str(path), "exec"), module.__dict__)
    except BaseException:
        sys.modules.pop(name, None)
        raise
    origin = getattr(module, "__file__", None)
    if origin != str(EXTRACTOR_PATH) or Path(origin).resolve(strict=True) != EXTRACTOR_PATH:
        sys.modules.pop(name, None)
        raise EvidenceError(f"{name}: unexpected import origin {origin!r}")
    return module


core = load_extractor()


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


def verify_role(path: Path, identity: Mapping[str, Any], label: str) -> str:
    """Validate a runtime role's exact path, size and SHA-256 before use.

    Mirrors the accepted #104 verified-source contract for runner modules that
    are loaded from a pinned manifest.
    """
    _require(isinstance(identity, Mapping), f"{label}: identity must be an object")
    for key in ("path", "sha256", "size"):
        _require(key in identity, f"{label}: identity is missing {key}")
    declared = Path(identity["path"])
    _require(
        path == declared,
        f"{label}: path {path} != declared {declared}",
    )
    _require(path.is_file(), f"{label}: source missing at {path}")
    _require_int(identity["size"], f"{label} size")
    data = path.read_bytes()
    _require(
        len(data) == identity["size"],
        f"{label}: size {len(data)} != {identity['size']}",
    )
    digest = hashlib.sha256(data).hexdigest()
    _require(
        digest == identity["sha256"],
        f"{label}: hash {digest} != {identity['sha256']}",
    )
    return digest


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


def validate_word_map(
    mapping: Sequence[Any], token_count: int, label: str
) -> list[int]:
    """Validate a BPE-to-word map before any indexing.

    Rejects non-integer and bool indices, negative or out-of-range words, and a
    map that fails to cover every token or every word.
    """
    _require_int(token_count, f"{label} token_count")
    _require(token_count > 0, f"{label}: token_count must be positive")
    _require(
        isinstance(mapping, (list, tuple)),
        f"{label}: map must be a sequence",
    )
    _require(len(mapping) > 0, f"{label}: map is empty")
    normalized: list[int] = []
    for position, word in enumerate(mapping):
        _require_int(word, f"{label} index at position {position}")
        _require(
            0 <= word < token_count,
            f"{label}: word index {word} at position {position} out of range",
        )
        normalized.append(word)
    covered = set(normalized)
    _require(
        covered == set(range(token_count)),
        f"{label}: map does not cover every word "
        f"(missing {sorted(set(range(token_count)) - covered)[:5]})",
    )
    return normalized


def validate_selected_indices(
    indices: Sequence[Any], source_count: int, label: str = "selected source"
) -> list[int]:
    """Validate the frozen U-LONGEST source selection before extraction.

    Rejects anything that is not a real ``int`` (notably ``bool``), duplicates,
    negatives and out-of-range indices. An empty selection is allowed: the
    unchanged extractor already turns it into ``NO_ALIGNED_TARGET_TOKEN`` and
    that accepted behaviour must not change.
    """
    _require_int(source_count, f"{label} source_count")
    _require(source_count > 0, f"{label}: source_count must be positive")
    _require(
        isinstance(indices, (list, tuple)),
        f"{label}: selection must be a sequence",
    )
    normalized = [_require_int(index, f"{label} index") for index in indices]
    _require(
        len(set(normalized)) == len(normalized),
        f"{label}: duplicate indices",
    )
    for index in normalized:
        _require(
            0 <= index < source_count,
            f"{label}: index {index} out of range",
        )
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
    selected_indices = validate_selected_indices(
        alignment["selected_source_indices"],
        len(source_tokens),
        f"{case_id} selected source",
    )
    _require(
        selected_indices == recomputed,
        f"{case_id}: selected source indices differ from frozen selection",
    )
    selected = validate_pairs(
        [[index, index] for index in selected_indices],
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
    source_map = validate_word_map(source_map, len(source_tokens), f"{case_id} source map")
    target_map = validate_word_map(target_map, len(target_tokens), f"{case_id} target map")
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
        "selected_source_indices": selected_indices,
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
    sim: np.ndarray,
    source_map: Sequence[int],
    target_map: Sequence[int],
    source_count: int | None = None,
    target_count: int | None = None,
) -> tuple[list[list[int]], list[list[int]]]:
    """Reproduce the frozen mutual ArgMax BPE links and collapsed word pairs."""
    _require(sim.ndim == 2, "similarity must be 2-D")
    _require(
        isinstance(sim, np.ndarray),
        "similarity must be an ndarray",
    )
    _require(
        sim.shape == (len(source_map), len(target_map)),
        f"similarity shape {sim.shape} does not match maps "
        f"({len(source_map)}, {len(target_map)})",
    )
    _require(np.isfinite(sim).all(), "similarity contains non-finite values")
    _require(len(source_map) > 0 and len(target_map) > 0, "empty alignment side")
    # The validated maps are integral and in range; an explicit word count is
    # optional because the mutual ArgMax pass only needs the index domain.
    source_words = _map_domain_size(source_map, source_count, "source")
    target_words = _map_domain_size(target_map, target_count, "target")
    _require(
        set(source_map) == set(range(source_words)),
        "source map does not cover every word",
    )
    _require(
        set(target_map) == set(range(target_words)),
        "target map does not cover every word",
    )
    forward = np.eye(sim.shape[1])[sim.argmax(axis=1)]
    backward = np.eye(sim.shape[0])[sim.argmax(axis=0)]
    inter = forward * backward.transpose()
    links = [[int(i), int(j)] for i, j in np.argwhere(inter > 0)]
    pairs = sorted({(int(source_map[i]), int(target_map[j])) for i, j in links})
    return [[int(source), int(target)] for source, target in pairs], links


def _map_domain_size(
    mapping: Sequence[Any], declared: int | None, label: str
) -> int:
    """Return the word-count domain for a map, validating indices first."""
    total = max((_require_int(word, f"{label} map index") for word in mapping), default=-1)
    _require(total >= 0, f"{label} map is empty")
    domain = total + 1
    if declared is not None:
        _require_int(declared, f"{label} count")
        _require(
            domain == declared,
            f"{label} map covers {domain} words but {declared} were declared",
        )
    return domain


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
    source_map = validate_word_map(
        source_map, len(source_tokens), "source map"
    )
    target_map = validate_word_map(
        target_map, len(target_tokens), "target map"
    )
    _require(
        len(source_map) > 0 and len(target_map) > 0,
        "alignment side has no BPE pieces",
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
        reasons: list[str] = []
        # Every piece is evaluated and retained for diagnostics. The rejection
        # precedence is unchanged: the first failure in ascending piece order is
        # the recorded reason, and later evidence cannot revive a rejected target.
        for position in pieces[target_word]:
            column = sim[:, position]
            maximum = float(column.max())
            row = {
                "target_piece": position,
                # max_cosine is the transformed SimAlign similarity
                # (cosine_similarity + 1) / 2, not the raw cosine.
                "max_cosine": maximum,
                "max_cosine_kind": "transformed_simalign_similarity",
                "tie_source_pieces": [],
                "tie_source_words": [],
            }
            if not np.isfinite(maximum) or maximum <= 0.0:
                row["status"] = REASON_NONPOSITIVE
                piece_rows.append(row)
                reasons.append(REASON_NONPOSITIVE)
                continue
            ties = [int(index) for index in np.flatnonzero(column == maximum)]
            words = sorted({int(source_map[index]) for index in ties})
            row["tie_source_pieces"] = ties
            row["tie_source_words"] = words
            if len(words) != 1:
                row["status"] = REASON_TIE_ACROSS
                piece_rows.append(row)
                reasons.append(REASON_TIE_ACROSS)
                continue
            owner = words[0]
            if not core.is_lexical(source_tokens[owner]["surface"]):
                row["status"] = REASON_SOURCE_NONLEXICAL
                piece_rows.append(row)
                reasons.append(REASON_SOURCE_NONLEXICAL)
                continue
            row["status"] = "ELIGIBLE"
            piece_rows.append(row)
            owners.add(owner)
        if not reasons and len(owners) != 1:
            reasons.append(REASON_DIVERGENT)
        if reasons:
            audit.append(
                {
                    "target_word": target_word,
                    "status": "REJECTED",
                    "reason": reasons[0],
                    "reasons_all": reasons,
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
                "reasons_all": [],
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
    selected = validate_selected_indices(
        list(selected_source_indices)
        if not isinstance(selected_source_indices, (list, tuple))
        else selected_source_indices,
        source_count,
    )
    result = core.extract_target_span(
        target_text, list(target_tokens), pairs, source_count, selected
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
