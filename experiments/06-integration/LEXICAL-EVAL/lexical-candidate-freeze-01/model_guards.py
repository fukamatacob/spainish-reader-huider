#!/usr/bin/env python3
"""Pure model-input guards shared by the compact aligner adapter and tests."""

from __future__ import annotations

from typing import Any, Sequence

from candidate_contracts import CandidateError
from candidate_runner import canonical_json, sha256_bytes

MAX_LENGTH = 512


def validate_bpe_lengths(source_bpe: Sequence[str], target_bpe: Sequence[str]) -> None:
    if not source_bpe or not target_bpe:
        raise CandidateError("BPE sequences must be non-empty")
    if any(not item for item in source_bpe) or any(not item for item in target_bpe):
        raise CandidateError("BPE sequence contains an empty token")
    if len(source_bpe) + 2 > MAX_LENGTH or len(target_bpe) + 2 > MAX_LENGTH:
        raise CandidateError(
            f"BPE sequence exceeds the original maximum length {MAX_LENGTH}: "
            f"source={len(source_bpe)}, target={len(target_bpe)}"
        )


def _matrix(value: Any, name: str) -> list[list[int]]:
    if not isinstance(value, (list, tuple)) or len(value) != 2:
        raise CandidateError(f"{name} must have batch dimension 2")
    rows = []
    for row in value:
        if not isinstance(row, (list, tuple)) or not row:
            raise CandidateError(f"{name} rows must be non-empty sequences")
        values = []
        for item in row:
            if type(item) is not int:
                raise CandidateError(f"{name} must contain integers only")
            values.append(item)
        rows.append(values)
    if len(rows[0]) != len(rows[1]):
        raise CandidateError(f"{name} rows must have one padded length")
    return rows


def validate_token_id_rows(input_ids: Any, expected_rows: Sequence[Sequence[int]]) -> None:
    ids = _matrix(input_ids, "input_ids")
    if len(expected_rows) != 2:
        raise CandidateError("expected token-id rows must have batch size 2")
    for row_index, expected in enumerate(expected_rows):
        if not expected:
            raise CandidateError(f"expected token-id row {row_index} is empty")
        actual = ids[row_index]
        if len(actual) < len(expected) or actual[: len(expected)] != list(expected):
            raise CandidateError(f"input_ids row {row_index} does not match tokenization")
        if any(value not in (0,) for value in actual[len(expected) :]):
            raise CandidateError(f"input_ids row {row_index} has unexpected padding")


def validate_model_input_arrays(
    input_ids: Any,
    attention_mask: Any,
    token_type_ids: Any,
    source_bpe_count: int,
    target_bpe_count: int,
    max_length: int = MAX_LENGTH,
) -> dict[str, Any]:
    """Validate actual padded inputs and their correspondence to BPE lengths."""
    if type(source_bpe_count) is not int or type(target_bpe_count) is not int:
        raise CandidateError("BPE counts must be integers")
    if source_bpe_count <= 0 or target_bpe_count <= 0:
        raise CandidateError("BPE counts must be positive")
    if source_bpe_count + 2 > max_length or target_bpe_count + 2 > max_length:
        raise CandidateError("BPE count exceeds maximum sequence length")
    ids = _matrix(input_ids, "input_ids")
    masks = _matrix(attention_mask, "attention_mask")
    types = _matrix(token_type_ids, "token_type_ids")
    sequence_length = len(ids[0])
    if sequence_length > max_length:
        raise CandidateError(f"model input length {sequence_length} exceeds {max_length}")
    expected_length = max(source_bpe_count, target_bpe_count) + 2
    if sequence_length != expected_length:
        raise CandidateError(
            f"model input length {sequence_length} does not match BPE lengths "
            f"({source_bpe_count}, {target_bpe_count})"
        )
    if len(masks[0]) != sequence_length or len(types[0]) != sequence_length:
        raise CandidateError("input, mask and token-type lengths differ")
    expected_sums = (source_bpe_count + 2, target_bpe_count + 2)
    for row_index, expected in enumerate(expected_sums):
        if sum(masks[row_index]) != expected:
            raise CandidateError(
                f"attention mask row {row_index} has {sum(masks[row_index])} active tokens, "
                f"expected {expected}"
            )
        if any(value != 1 for value in masks[row_index][:expected]):
            raise CandidateError(f"attention mask row {row_index} is not contiguous")
        if any(value != 0 for value in masks[row_index][expected:]):
            raise CandidateError(f"attention mask row {row_index} has non-zero padding")
        if masks[row_index][0] != 1 or masks[row_index][expected - 1] != 1:
            raise CandidateError(f"attention mask row {row_index} misses a special token")
    if any(value != 0 for row in types for value in row):
        raise CandidateError("unexpected token_type_ids values")
    evidence = {
        "input_ids": ids,
        "attention_mask": masks,
        "token_type_ids": types,
        "sequence_length": sequence_length,
        "source_bpe_count": source_bpe_count,
        "target_bpe_count": target_bpe_count,
        "input_ids_sha256": sha256_bytes(canonical_json(ids)),
        "attention_mask_sha256": sha256_bytes(canonical_json(masks)),
        "token_type_ids_sha256": sha256_bytes(canonical_json(types)),
        "max_length": max_length,
        "truncated": False,
    }
    return evidence
