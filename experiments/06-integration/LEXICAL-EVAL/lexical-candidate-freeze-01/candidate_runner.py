#!/usr/bin/env python3
"""Phase 0 orchestration for LEXICAL-CANDIDATE-FREEZE-01.

The runner has no neural imports at module scope.  Asset verification, input
validation, result assembly and manifest generation are pure Python and can be
tested with synthetic backends.  Production backends live in ``adapters.py``
and are imported only by the ``run`` command.
"""

from __future__ import annotations

import argparse
import hashlib
import importlib.metadata
import json
import platform
import sys
import unicodedata
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any, Callable, Iterable

SCHEMA_VERSION = "lexical-candidate-freeze-run-v1"
FREEZE_SCHEMA = "lexical-candidate-freeze-spec-v2"
TRUSTED_IDENTITIES_PATH = Path(__file__).resolve().parent / "manifests/freeze-identities.json"
CANDIDATE_A = "bergamot_native_u_longest"
CANDIDATE_B = "bergamot_simalign_int8_argmax_u_longest"
REQUIRED_ASSETS = (
    "bergamot_model",
    "bergamot_vocab",
    "bergamot_shortlist",
    "bergamot_config",
    "bergamot_probe",
    "u_inventory",
    "simalign_onnx",
    "simalign_tokenizer",
    "simalign_tokenizer_config",
    "simalign_vocab",
    "simalign_config",
    "bergamot_requirements",
    "simalign_requirements",
)
COMBINING = {"Mn", "Mc", "Me"}


class CandidateError(ValueError):
    """Base class for fail-closed runner errors."""


class InputError(CandidateError):
    """Malformed or duplicate external input."""


class AssetError(CandidateError):
    """Missing or changed frozen asset."""


class SelectionError(CandidateError):
    """Invalid source-span selection."""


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
    return json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8")


def write_jsonl(path: Path, records: Iterable[dict[str, Any]]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(b"".join(canonical_json(record) + b"\n" for record in records))


def read_jsonl(path: Path) -> list[dict[str, Any]]:
    data = path.read_bytes()
    if not data.endswith(b"\n"):
        raise InputError(f"{path}: input must end with a newline")
    lines = data.split(b"\n")[:-1]
    if any(not line.strip() for line in lines):
        raise InputError(f"{path}: blank JSONL line")
    return [json.loads(line.decode("utf-8")) for line in lines]


def utf16_len(text: str) -> int:
    return len(text.encode("utf-16-le")) // 2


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
    if not isinstance(start, int) or not isinstance(end, int):
        raise InputError("UTF-16 offsets must be integers")
    if start < 0 or end < start or end > utf16_len(text):
        raise InputError(f"UTF-16 range [{start},{end}) out of bounds")
    _, u16_to_cp = _utf16_tables(text)
    if start not in u16_to_cp or end not in u16_to_cp:
        raise InputError(f"UTF-16 range [{start},{end}) splits a surrogate pair")
    return text[u16_to_cp[start] : u16_to_cp[end]]


def validate_tap(sentence: str, tap: Any, label: str = "tap") -> dict[str, Any]:
    if not isinstance(tap, dict) or set(tap) != {"surface", "start_utf16", "end_utf16"}:
        raise InputError(f"{label} must contain exactly surface, start_utf16, end_utf16")
    surface = tap["surface"]
    start = tap["start_utf16"]
    end = tap["end_utf16"]
    if not isinstance(surface, str) or not surface:
        raise InputError(f"{label}.surface must be a non-empty string")
    if type(start) is not int or type(end) is not int:
        raise InputError(f"{label} offsets must be integers (booleans are not allowed)")
    if start < 0 or end <= start:
        raise InputError(f"{label} has an invalid range")
    actual = utf16_slice(sentence, start, end)
    if actual != surface:
        raise InputError(f"{label} does not equal the exact UTF-16 slice")
    if unicodedata.category(surface[0]) in COMBINING:
        raise InputError(f"{label} starts with a combining mark")
    cp_to_u16, u16_to_cp = _utf16_tables(sentence)
    start_cp = u16_to_cp[start]
    end_cp = u16_to_cp[end]
    if end_cp < len(sentence) and unicodedata.category(sentence[end_cp]) in COMBINING:
        raise InputError(f"{label} ends inside a combining sequence")
    return {"surface": surface, "start_utf16": start, "end_utf16": end}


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


def load_input(path: Path) -> tuple[list[InputRow], str]:
    data = path.read_bytes()
    file_sha = sha256_bytes(data)
    try:
        text = data.decode("utf-8")
    except UnicodeDecodeError as exc:
        raise InputError(f"{path}: not valid UTF-8: {exc}") from exc
    if not text.endswith("\n"):
        raise InputError(f"{path}: input must end with a newline")
    lines = text.split("\n")[:-1]
    if not lines:
        raise InputError(f"{path}: input is empty")
    if any(not line.strip() for line in lines):
        raise InputError(f"{path}: blank JSONL line")
    rows: list[InputRow] = []
    seen: set[str] = set()
    reserved = {"__WARMUP__"}
    for number, line in enumerate(lines, start=1):
        try:
            value = json.loads(line)
        except json.JSONDecodeError as exc:
            raise InputError(f"{path}:{number}: invalid JSON: {exc}") from exc
        if not isinstance(value, dict):
            raise InputError(f"{path}:{number}: record must be an object")
        if set(value) != {"case_id", "sentence", "tap"}:
            raise InputError(f"{path}:{number}: record must contain exactly case_id, sentence, tap")
        case_id = value["case_id"]
        sentence = value["sentence"]
        if not isinstance(case_id, str) or not case_id.strip():
            raise InputError(f"{path}:{number}: case_id must be a non-empty string")
        if case_id in seen:
            raise InputError(f"{path}:{number}: duplicate case_id {case_id!r}")
        if case_id in reserved:
            raise InputError(f"{path}:{number}: reserved case_id {case_id!r}")
        if any(ord(char) < 32 or ord(char) == 127 for char in case_id):
            raise InputError(f"{path}:{number}: case_id contains control characters")
        if not isinstance(sentence, str) or not sentence.strip():
            raise InputError(f"{path}:{number}: sentence must be a non-empty string")
        tap = validate_tap(sentence, value["tap"], f"{case_id}/tap")
        seen.add(case_id)
        rows.append(
            InputRow(
                case_id=case_id,
                sentence=sentence,
                tap=tap,
                line_sha256=sha256_bytes(line.encode("utf-8")),
                line_number=number,
            )
        )
    return rows, file_sha


def load_trusted_identities(path: Path = TRUSTED_IDENTITIES_PATH) -> dict[str, Any]:
    """Load the reviewed, hash-only identity manifest (never caller hashes)."""
    data = json.loads(path.read_text(encoding="utf-8"))
    raw_assets = data.get("assets")
    if not isinstance(raw_assets, list):
        raise AssetError("trusted identities must contain an assets list")
    assets = {}
    for item in raw_assets:
        if not isinstance(item, dict) or set(item) != {"role", "bytes", "sha256"}:
            raise AssetError("trusted identity entries must contain role, bytes, sha256")
        role = item["role"]
        if role not in REQUIRED_ASSETS or role in assets:
            raise AssetError(f"unexpected or duplicate trusted role {role!r}")
        if not isinstance(item["bytes"], int) or item["bytes"] < 0:
            raise AssetError(f"{role}: invalid trusted bytes")
        if not isinstance(item["sha256"], str) or len(item["sha256"]) != 64:
            raise AssetError(f"{role}: invalid trusted sha256")
        assets[role] = {"bytes": item["bytes"], "sha256": item["sha256"].lower()}
    missing = [role for role in REQUIRED_ASSETS if role not in assets]
    if missing:
        raise AssetError(f"trusted identities missing roles: {', '.join(missing)}")
    code = data.get("code")
    if not isinstance(code, dict) or not all(isinstance(k, str) and isinstance(v, str) for k, v in code.items()):
        raise AssetError("trusted identities must contain a code hash map")
    return {"assets": assets, "code": dict(code), "source": str(path)}


def load_freeze_spec(path: Path) -> dict[str, Any]:
    value = json.loads(path.read_text(encoding="utf-8"))
    if value.get("schema_version") != FREEZE_SCHEMA:
        raise AssetError(f"freeze spec schema must be {FREEZE_SCHEMA}")
    assets = value.get("assets")
    if not isinstance(assets, dict):
        raise AssetError("freeze spec must contain an assets object")
    missing = [role for role in REQUIRED_ASSETS if role not in assets]
    extra = sorted(set(assets) - set(REQUIRED_ASSETS))
    if missing:
        raise AssetError(f"freeze spec missing assets: {', '.join(missing)}")
    if extra:
        raise AssetError(f"freeze spec has unknown assets: {', '.join(extra)}")
    resolved = {}
    for role, item in assets.items():
        if not isinstance(item, dict) or set(item) != {"path"}:
            raise AssetError(f"{role}: path-only entry required; caller hashes are not trusted")
        raw_path = Path(item["path"])
        if not raw_path.is_absolute():
            raw_path = path.parent / raw_path
        resolved[role] = raw_path
    return {
        "schema_version": FREEZE_SCHEMA,
        "task": "LEXICAL-CANDIDATE-FREEZE-01",
        "assets": resolved,
        "source": str(path),
    }


def verify_freeze(
    spec: dict[str, Any], identities: dict[str, Any] | None = None
) -> dict[str, Any]:
    identities = identities or load_trusted_identities()
    trusted_assets = identities["assets"]
    assets = {}
    errors = []
    for role in REQUIRED_ASSETS:
        path = spec["assets"][role]
        trusted = trusted_assets[role]
        if not path.is_file():
            errors.append(f"{role}: missing {path}")
            continue
        actual_bytes = path.stat().st_size
        actual_sha = sha256_file(path)
        if actual_bytes != trusted["bytes"]:
            errors.append(f"{role}: bytes {actual_bytes} != trusted {trusted['bytes']}")
        if actual_sha != trusted["sha256"]:
            errors.append(f"{role}: sha256 {actual_sha} != trusted {trusted['sha256']}")
        assets[role] = {
            "path": str(path),
            "bytes": actual_bytes,
            "sha256": actual_sha,
            "runner_access": "read-only",
        }
    if errors:
        raise AssetError("asset identity mismatch against trusted manifest:\n" + "\n".join(errors))
    manifest = {
        "schema_version": "lexical-candidate-freeze-manifest-v2",
        "task": "LEXICAL-CANDIDATE-FREEZE-01",
        "assets": assets,
        "trusted_identities_sha256": sha256_file(Path(identities["source"])),
        "trusted_code": identities["code"],
        "bundle_inventory": [
            {"role": role, "bytes": assets[role]["bytes"], "sha256": assets[role]["sha256"]}
            for role in REQUIRED_ASSETS
        ],
        "bundle_bytes": sum(assets[role]["bytes"] for role in REQUIRED_ASSETS),
    }
    return manifest


def code_hashes(paths: Iterable[Path]) -> dict[str, str]:
    result = {}
    for path in paths:
        if path.is_file():
            result[str(path)] = sha256_file(path)
    return result


def dependency_versions() -> dict[str, str | None]:
    versions = {}
    for name in ("torch", "transformers", "onnx", "onnxruntime", "regex", "numpy"):
        try:
            versions[name] = importlib.metadata.version(name)
        except importlib.metadata.PackageNotFoundError:
            versions[name] = None
    return versions


def enrich_freeze_manifest(manifest: dict[str, Any], spec_path: Path) -> dict[str, Any]:
    base = Path(__file__).resolve().parent
    accepted = [
        base.parent / "bergamot-desktop-01/run_bergamot.py",
        base.parent / "mwe-source-unit-01/mwe_core.py",
        base.parent / "aligner-compact-01/compact_aligner.py",
        base.parent / "aligner-compact-01/compact_common.py",
        base.parent / "simalign-desktop-01/simalign_core.py",
        base.parents[4] / "simalign-desktop-01/experiments/06-integration/LEXICAL-EVAL/simalign-desktop-01/.simalign-src/simalign/__init__.py",
        base.parents[4] / "simalign-desktop-01/experiments/06-integration/LEXICAL-EVAL/simalign-desktop-01/.simalign-src/simalign/simalign.py",
        base.parents[4] / "simalign-desktop-01/experiments/06-integration/LEXICAL-EVAL/simalign-desktop-01/.simalign-src/simalign/utils.py",
    ]
    manifest["freeze_spec_sha256"] = sha256_file(spec_path)
    manifest["code"] = code_hashes([base / "candidate_runner.py", base / "adapters.py", base / "model_guards.py", *accepted])
    manifest["runtime"] = {
        "python": sys.version.split()[0],
        "platform": platform.platform(),
        "machine": platform.machine(),
        "dependencies": dependency_versions(),
    }
    return manifest


def validate_selection(row: InputRow, selection: SpanSelection) -> None:
    if selection.status not in {"TAP_ONLY", "EXPRESSION_SELECTED", "AMBIGUOUS"}:
        raise SelectionError(f"unknown selection status {selection.status!r}")
    if selection.candidate_status not in {"NO_CANDIDATE", "UNIQUE", "MULTIPLE"}:
        raise SelectionError(f"unknown candidate status {selection.candidate_status!r}")
    expected = {
        "TAP_ONLY": ("NO_CANDIDATE", True),
        "EXPRESSION_SELECTED": ("UNIQUE", False),
        "AMBIGUOUS": ("MULTIPLE", True),
    }
    expected_candidate, expected_is_tap = expected[selection.status]
    if selection.candidate_status != expected_candidate:
        raise SelectionError("candidate status does not match selection status")
    if selection.selected_is_tap != expected_is_tap:
        raise SelectionError("selected_is_tap does not match selection status")
    if not isinstance(selection.selected_span, dict) or set(selection.selected_span) != {
        "surface",
        "start_utf16",
        "end_utf16",
    }:
        raise SelectionError("selected_span keys")
    validate_tap(row.sentence, selection.selected_span, "selected_span")
    if not (
        selection.selected_span["start_utf16"] <= row.tap["start_utf16"]
        and selection.selected_span["end_utf16"] >= row.tap["end_utf16"]
    ):
        raise SelectionError("selected span does not contain the tap")


def validate_translation(row: InputRow, translation: Translation | None) -> Translation:
    if translation is None:
        raise CandidateError("translation missing")
    if not isinstance(translation.text, str) or not translation.text:
        raise CandidateError("translation is empty")
    actual = sha256_text(translation.text)
    if translation.sha256 != actual:
        raise CandidateError("translation sha256 mismatch")
    return translation


def validate_target_span(text: str, span: Any) -> dict[str, Any]:
    if not isinstance(span, dict) or set(span) != {"surface", "start", "end"}:
        raise CandidateError("target span must contain exactly surface, start, end")
    surface = span["surface"]
    start = span["start"]
    end = span["end"]
    if not isinstance(surface, str) or not surface:
        raise CandidateError("target span surface must be a non-empty string")
    if type(start) is not int or type(end) is not int:
        raise CandidateError("target span offsets must be integers")
    if start < 0 or end <= start:
        raise CandidateError("target span has an invalid range")
    if end > utf16_len(text):
        raise CandidateError("target span is outside the machine translation")
    if utf16_slice(text, start, end) != surface:
        raise CandidateError("target span does not match the machine translation")
    return {"surface": surface, "start": start, "end": end}


def normalize_candidate(
    name: str,
    result: CandidateResult,
    mt_text: str,
    mt_sha256: str,
) -> dict[str, Any]:
    if not isinstance(result, CandidateResult):
        return {
            "method": name,
            "status": "ERROR",
            "target_en_span": None,
            "primary_translation": None,
            "abstention_reason": None,
            "error": {"code": "INVALID_CANDIDATE_RESULT", "message": "backend returned a non-CandidateResult"},
            "evidence": {},
            "mt_sha256": mt_sha256,
        }
    if result.status not in {"OK", "ABSTAIN", "ERROR"}:
        return {
            "method": name,
            "status": "ERROR",
            "target_en_span": None,
            "primary_translation": None,
            "abstention_reason": None,
            "error": {"code": "INVALID_STATUS", "message": f"unknown status {result.status!r}"},
            "evidence": result.evidence,
            "mt_sha256": mt_sha256,
        }
    try:
        evidence = dict(result.evidence)
    except Exception as exc:  # noqa: BLE001
        return {
            "method": name,
            "status": "ERROR",
            "target_en_span": None,
            "primary_translation": None,
            "abstention_reason": None,
            "error": {"code": "INVALID_EVIDENCE", "message": f"{type(exc).__name__}: {exc}"},
            "evidence": {},
            "mt_sha256": mt_sha256,
        }
    evidence_mt = evidence.pop("mt_sha256", mt_sha256)
    if evidence_mt != mt_sha256:
        return {
            "method": name,
            "status": "ERROR",
            "target_en_span": None,
            "primary_translation": None,
            "abstention_reason": None,
            "error": {"code": "SHARED_MT_MISMATCH", "message": "candidate evidence used different MT"},
            "evidence": evidence,
            "mt_sha256": evidence_mt,
        }
    if result.status == "OK":
        try:
            span = validate_target_span(mt_text, result.target_en_span)
        except Exception as exc:  # noqa: BLE001 - per-candidate error, never abort the case
            return {
                "method": name,
                "status": "ERROR",
                "target_en_span": None,
                "primary_translation": None,
                "abstention_reason": None,
                "error": {"code": "INVALID_TARGET_SPAN", "message": str(exc)},
                "evidence": evidence,
                "mt_sha256": mt_sha256,
            }
        if result.primary_translation != span["surface"]:
            return {
                "method": name,
                "status": "ERROR",
                "target_en_span": None,
                "primary_translation": None,
                "abstention_reason": None,
                "error": {"code": "INVALID_PRIMARY", "message": "primary translation differs from target span"},
                "evidence": evidence,
                "mt_sha256": mt_sha256,
            }
        return {
            "method": name,
            "status": "OK",
            "target_en_span": span,
            "primary_translation": span["surface"],
            "abstention_reason": None,
            "error": None,
            "evidence": evidence,
            "mt_sha256": mt_sha256,
        }
    if result.status == "ABSTAIN":
        if result.target_en_span is not None or result.primary_translation is not None:
            return {
                "method": name,
                "status": "ERROR",
                "target_en_span": None,
                "primary_translation": None,
                "abstention_reason": None,
                "error": {"code": "INVALID_ABSTAIN", "message": "ABSTAIN candidate has a target span"},
                "evidence": evidence,
                "mt_sha256": mt_sha256,
            }
        if not isinstance(result.abstention_reason, str) or not result.abstention_reason:
            return {
                "method": name,
                "status": "ERROR",
                "target_en_span": None,
                "primary_translation": None,
                "abstention_reason": None,
                "error": {"code": "ABSTAIN_REASON_MISSING", "message": "ABSTAIN reason is empty"},
                "evidence": evidence,
                "mt_sha256": mt_sha256,
            }
        return {
            "method": name,
            "status": "ABSTAIN",
            "target_en_span": None,
            "primary_translation": None,
            "abstention_reason": result.abstention_reason,
            "error": None,
            "evidence": evidence,
            "mt_sha256": mt_sha256,
        }
    return {
        "method": name,
        "status": "ERROR",
        "target_en_span": None,
        "primary_translation": None,
        "abstention_reason": None,
        "error": result.error or {"code": "CANDIDATE_ERROR", "message": "candidate reported an error"},
        "evidence": evidence,
        "mt_sha256": mt_sha256,
    }


def _error_result(code: str, message: str, evidence: dict[str, Any] | None = None) -> CandidateResult:
    return CandidateResult(
        status="ERROR",
        target_en_span=None,
        primary_translation=None,
        abstention_reason=None,
        evidence=evidence or {},
        error={"code": code, "message": message},
    )


def _base_record(row: InputRow, input_sha256: str) -> dict[str, Any]:
    return {
        "schema_version": SCHEMA_VERSION,
        "task": "LEXICAL-CANDIDATE-FREEZE-01",
        "case_id": row.case_id,
        "input": {
            "file_sha256": input_sha256,
            "line_sha256": row.line_sha256,
            "sentence_sha256": sha256_text(row.sentence),
            "tap": row.tap,
        },
        "source_selection": None,
        "machine_translation": None,
        "candidates": {},
        "shared_mt_identical": False,
        "status": "ERROR",
    }


def evaluate(
    rows: list[InputRow],
    input_sha256: str,
    backends: Backends,
    output_dir: Path,
    freeze_manifest: dict[str, Any],
) -> dict[str, Any]:
    output_dir.mkdir(parents=True, exist_ok=True)
    records: list[dict[str, Any]] = []
    translations: dict[str, Translation] = {}
    selections: dict[str, SpanSelection] = {}
    translation_errors: dict[str, str] = {}

    for row in rows:
        try:
            selection = backends.select_span(row)
            validate_selection(row, selection)
            selections[row.case_id] = selection
        except Exception as exc:  # noqa: BLE001 - preserve a per-case failure
            translation_errors[row.case_id] = f"SELECTION_ERROR: {type(exc).__name__}: {exc}"

    pending = [(row, selections[row.case_id]) for row in rows if row.case_id in selections]
    if pending:
        try:
            translated = backends.translate_batch(pending)
            if not isinstance(translated, dict):
                raise CandidateError("translate_batch did not return a mapping")
            translations = translated
        except Exception as exc:  # noqa: BLE001 - fail all pending cases closed
            for row, _ in pending:
                translation_errors[row.case_id] = f"TRANSLATION_ERROR: {type(exc).__name__}: {exc}"

    for row in rows:
        record = _base_record(row, input_sha256)
        selection = selections.get(row.case_id)
        if selection is None:
            record["candidates"] = {
                "A": normalize_candidate(CANDIDATE_A, _error_result("SELECTION_ERROR", translation_errors.get(row.case_id, "selection failed")), "", ""),
                "B": normalize_candidate(CANDIDATE_B, _error_result("SELECTION_ERROR", translation_errors.get(row.case_id, "selection failed")), "", ""),
            }
            record["status"] = "ERROR"
            records.append(record)
            continue
        record["source_selection"] = {
            "status": selection.status,
            "candidate_status": selection.candidate_status,
            "candidate_count": selection.candidate_count,
            "selected_span": selection.selected_span,
            "selected_is_tap": selection.selected_is_tap,
            "selector": selection.selector,
        }
        translation = translations.get(row.case_id)
        if row.case_id in translation_errors or translation is None:
            message = translation_errors.get(row.case_id, "translation missing")
            record["candidates"] = {
                "A": normalize_candidate(CANDIDATE_A, _error_result("TRANSLATION_ERROR", message), "", ""),
                "B": normalize_candidate(CANDIDATE_B, _error_result("TRANSLATION_ERROR", message), "", ""),
            }
            record["status"] = "ERROR"
            records.append(record)
            continue
        try:
            translation = validate_translation(row, translation)
        except Exception as exc:  # noqa: BLE001
            message = f"TRANSLATION_INVALID: {type(exc).__name__}: {exc}"
            record["candidates"] = {
                "A": normalize_candidate(CANDIDATE_A, _error_result("TRANSLATION_ERROR", message), "", ""),
                "B": normalize_candidate(CANDIDATE_B, _error_result("TRANSLATION_ERROR", message), "", ""),
            }
            record["status"] = "ERROR"
            records.append(record)
            continue

        mt_sha = translation.sha256
        record["machine_translation"] = {
            "text": translation.text,
            "sha256": mt_sha,
            "engine": "bergamot-translator",
            "shared_by_candidates": ["A", "B"],
        }
        candidate_a: CandidateResult
        candidate_b: CandidateResult
        try:
            candidate_a = backends.native_extract(row, selection, translation)
        except Exception as exc:  # noqa: BLE001
            candidate_a = _error_result("NATIVE_ERROR", f"{type(exc).__name__}: {exc}")
        try:
            candidate_b = backends.argmax_extract(row, selection, translation)
        except Exception as exc:  # noqa: BLE001
            candidate_b = _error_result("SIMALIGN_ERROR", f"{type(exc).__name__}: {exc}")

        record["candidates"]["A"] = normalize_candidate(CANDIDATE_A, candidate_a, translation.text, mt_sha)
        record["candidates"]["B"] = normalize_candidate(CANDIDATE_B, candidate_b, translation.text, mt_sha)
        candidate_statuses = [record["candidates"]["A"]["status"], record["candidates"]["B"]["status"]]
        if "ERROR" in candidate_statuses:
            record["status"] = "ERROR"
        elif "ABSTAIN" in candidate_statuses:
            record["status"] = "ABSTAIN"
        else:
            record["status"] = "OK"
        record["shared_mt_identical"] = (
            record["candidates"]["A"]["mt_sha256"] == record["candidates"]["B"]["mt_sha256"] == mt_sha
        )
        records.append(record)

    predictions_path = output_dir / "predictions.jsonl"
    raw_path = output_dir / "raw-evidence.jsonl"
    write_jsonl(predictions_path, records)
    write_jsonl(
        raw_path,
        [
            {
                "case_id": row.case_id,
                "sentence_sha256": sha256_text(row.sentence),
                "selection_evidence": record.get("source_selection"),
                "translation_evidence": translations[row.case_id].evidence if row.case_id in translations else None,
                "candidate_a_evidence": record["candidates"].get("A", {}).get("evidence"),
                "candidate_b_evidence": record["candidates"].get("B", {}).get("evidence"),
            }
            for row, record in zip(rows, records)
        ],
    )
    status_counts = {}
    for record in records:
        status_counts[record["status"]] = status_counts.get(record["status"], 0) + 1
    manifest = {
        "schema_version": "lexical-candidate-freeze-run-manifest-v1",
        "task": "LEXICAL-CANDIDATE-FREEZE-01",
        "input_file_sha256": input_sha256,
        "cases": len(rows),
        "case_ids_sha256": sha256_bytes(canonical_json([row.case_id for row in rows])),
        "freeze_manifest": freeze_manifest,
        "code_sha256": code_hashes([Path(__file__).resolve(), Path(__file__).resolve().parent / "adapters.py"]),
        "backend_identity": backends.identity,
        "outputs": {
            "predictions": {"bytes": predictions_path.stat().st_size, "sha256": sha256_file(predictions_path)},
            "raw_evidence": {"bytes": raw_path.stat().st_size, "sha256": sha256_file(raw_path)},
        },
        "status_counts": dict(sorted(status_counts.items())),
        "candidates": {"A": CANDIDATE_A, "B": CANDIDATE_B},
        "notes": [
            "One Bergamot translation per case is shared by both candidates.",
            "Candidate A uses Bergamot Native extraction; Candidate B uses the accepted INT8 SimAlign ArgMax model.",
            "No blind input, gold, scoring or threshold is part of this runner.",
        ],
    }
    (output_dir / "run-manifest.json").write_text(
        json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n", encoding="utf-8"
    )
    return manifest


def _is_relative_to(path: Path, parent: Path) -> bool:
    try:
        path.relative_to(parent)
        return True
    except ValueError:
        return False


def validate_output_location(output_dir: Path, input_path: Path, assets: Iterable[Path]) -> None:
    out = output_dir.resolve()
    source = input_path.resolve()
    if out == source or _is_relative_to(source, out):
        raise CandidateError("output path would overlap the input file")
    for asset in assets:
        asset = asset.resolve()
        if out == asset:
            raise CandidateError(f"output path equals a frozen asset: {asset}")
        if out == asset.parent:
            raise CandidateError(f"output path equals a frozen asset directory: {asset.parent}")
        if _is_relative_to(asset, out):
            raise CandidateError(f"output path is an ancestor of a frozen asset: {asset}")


def preflight(
    input_path: Path,
    freeze_spec_path: Path,
    output_dir: Path,
    identities_path: Path = TRUSTED_IDENTITIES_PATH,
) -> dict[str, Any]:
    rows, input_sha = load_input(input_path)
    spec = load_freeze_spec(freeze_spec_path)
    validate_output_location(output_dir, input_path, spec["assets"].values())
    identities = load_trusted_identities(identities_path)
    if identities.get("code"):
        from adapters import verify_accepted_code

        verify_accepted_code(identities["code"])
    freeze_manifest = enrich_freeze_manifest(verify_freeze(spec, identities), freeze_spec_path)
    output_dir.mkdir(parents=True, exist_ok=True)
    (output_dir / "freeze-manifest.json").write_text(
        json.dumps(freeze_manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    input_manifest = {
        "schema_version": "lexical-candidate-freeze-input-v1",
        "path": str(input_path),
        "sha256": input_sha,
        "records": len(rows),
        "unique_case_ids": len({row.case_id for row in rows}),
        "case_ids_sha256": sha256_bytes(canonical_json([row.case_id for row in rows])),
    }
    (output_dir / "input-manifest.json").write_text(
        json.dumps(input_manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    return {"input": input_manifest, "freeze": freeze_manifest}


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="command", required=True)
    check = sub.add_parser("preflight", help="validate input and assets; no model inference")
    check.add_argument("--input", type=Path, required=True)
    check.add_argument("--freeze-spec", type=Path, required=True)
    check.add_argument("--out", type=Path, required=True)
    run = sub.add_parser("run", help="run the end-to-end evaluation (neural inference)")
    run.add_argument("--input", type=Path, required=True)
    run.add_argument("--freeze-spec", type=Path, required=True)
    run.add_argument("--out", type=Path, required=True)
    args = parser.parse_args(argv)
    try:
        if args.command == "preflight":
            result = preflight(args.input, args.freeze_spec, args.out)
            print(json.dumps({"status": "PREFLIGHT_OK", "records": result["input"]["records"], "bundle_bytes": result["freeze"]["bundle_bytes"]}, sort_keys=True))
            return 0
        from adapters import production_backends

        rows, input_sha = load_input(args.input)
        spec = load_freeze_spec(args.freeze_spec)
        validate_output_location(args.out, args.input, spec["assets"].values())
        identities = load_trusted_identities()
        freeze_manifest = enrich_freeze_manifest(verify_freeze(spec, identities), args.freeze_spec)
        args.out.mkdir(parents=True, exist_ok=True)
        backends = production_backends(spec, args.out, identities["code"], identities["assets"])
        manifest = evaluate(rows, input_sha, backends, args.out, freeze_manifest)
        print(json.dumps({"status": "RUN_COMPLETE", "cases": manifest["cases"], "status_counts": manifest["status_counts"]}, sort_keys=True))
        return 0
    except CandidateError as exc:
        print(f"BLOCKED: {exc}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
