#!/usr/bin/env python3
"""Single source of shared candidate-runner types and exceptions."""

from __future__ import annotations

from dataclasses import dataclass, field
from typing import Any, Callable


class CandidateError(ValueError):
    """Base class for fail-closed runner errors."""


class InputError(CandidateError):
    """Malformed or duplicate external input."""


class AssetError(CandidateError):
    """Missing or changed frozen asset."""


class SelectionError(CandidateError):
    """Invalid source-span selection."""


@dataclass(frozen=True)
class InputRow:
    case_id: str
    sentence: str
    tap: dict[str, Any]
    line_sha256: str
    line_number: int


@dataclass
class SpanSelection:
    status: str
    selected_span: dict[str, Any]
    selected_is_tap: bool
    candidate_status: str
    candidate_count: int
    selector: str = "u_longest"


@dataclass
class Translation:
    text: str
    sha256: str
    evidence: dict[str, Any] = field(default_factory=dict)


@dataclass
class CandidateResult:
    status: str
    target_en_span: dict[str, Any] | None
    primary_translation: str | None
    abstention_reason: str | None
    evidence: dict[str, Any] = field(default_factory=dict)
    error: dict[str, Any] | None = None


@dataclass
class Backends:
    select_span: Callable[[InputRow], SpanSelection]
    translate_batch: Callable[[list[tuple[InputRow, SpanSelection]]], dict[str, Translation]]
    native_extract: Callable[[InputRow, SpanSelection, Translation], CandidateResult]
    argmax_extract: Callable[[InputRow, SpanSelection, Translation], CandidateResult]
    identity: dict[str, Any] = field(default_factory=dict)
