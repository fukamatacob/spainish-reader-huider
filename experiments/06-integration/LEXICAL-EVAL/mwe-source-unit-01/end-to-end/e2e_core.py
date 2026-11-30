#!/usr/bin/env python3
"""Frozen-evidence reuse primitives for MWE-SOURCE-UNIT-02."""

from __future__ import annotations

import hashlib
import importlib.util
import json
import sys
from pathlib import Path
from typing import Any

BASE_DIR = Path(__file__).resolve().parent
if str(BASE_DIR.parent) not in sys.path:
    sys.path.insert(0, str(BASE_DIR.parent))
WORKTREE = BASE_DIR.parents[4]
WORKTREES = BASE_DIR.parents[5]
BERGAMOT_WT = WORKTREES / "bergamot-desktop-01"
SIMALIGN_WT = WORKTREES / "simalign-desktop-01"
BERGAMOT_EXP = BERGAMOT_WT / "experiments/06-integration/LEXICAL-EVAL/bergamot-desktop-01"
SIMALIGN_EXP = SIMALIGN_WT / "experiments/06-integration/LEXICAL-EVAL/simalign-desktop-01"
B_DIR = BASE_DIR / "local-artifacts" / "b"
MWE_DIR = BASE_DIR / "local-artifacts" / "mwe"

INPUT_SHA256 = "50b2cacdbc4bee72a4eb0a94b6b16e1684686ff36e527772ae63b35cd7a4521e"
PROJECTION_SHA256 = "8652dc300ff19472afa9ea39f645472b5ce67dd7e0122c734c6f0f9cd1b2170d"
MWE_ARCHIVE_SHA256 = "c20f5be6c51c6144660d7f879f407c741ec3f4c0e6637c556c04f396fa1e2366"
B_ARCHIVE_SHA256 = "686ea1d727c865993dcb9a785c59b209d460e9c895e0b82ce080f0ebb3e8e2e8"
MT_SHA256 = "597930444f1dd237074b18d28813de4c74e248f54fdfe080c09a6cf8ea07435b"
U_UNIQUE_SHA256 = "29151e335cb7643d47878e16440d9e410906f7625f3bf64df9ccbf667db63c97"
U_LONGEST_SHA256 = "1aadd14c569abdf674319e586c4534da470f281388bdd7b669766645e6b37b82"
METHODS = ("native", "html", "argmax", "itermax")
POLICIES = ("baseline", "u_unique", "u_longest")


class E2EError(ValueError):
    pass


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def canonical_json(value: Any) -> bytes:
    return json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8")


def read_jsonl(path: Path) -> list[dict[str, Any]]:
    data = path.read_bytes()
    if not data.endswith(b"\n"):
        raise E2EError(f"{path}: missing final newline")
    lines = data.split(b"\n")[:-1]
    if any(not line for line in lines):
        raise E2EError(f"{path}: empty JSONL line")
    return [json.loads(line.decode("utf-8")) for line in lines]


def write_jsonl(path: Path, records: list[dict[str, Any]]) -> None:
    path.write_bytes(b"".join(canonical_json(record) + b"\n" for record in records))


def load_bergamot_reference():
    source = BERGAMOT_EXP / "run_bergamot.py"
    spec = importlib.util.spec_from_file_location("e2e_bergamot_reference", source)
    if spec is None or spec.loader is None:
        raise E2EError(f"cannot load Bergamot reference: {source}")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def load_simalign_reference():
    if str(SIMALIGN_EXP) not in sys.path:
        sys.path.insert(0, str(SIMALIGN_EXP))
    source = SIMALIGN_EXP / "simalign_core.py"
    spec = importlib.util.spec_from_file_location("e2e_simalign_core", source)
    if spec is None or spec.loader is None:
        raise E2EError(f"cannot load SimAlign core: {source}")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def load_bundle() -> dict[str, Any]:
    projection = read_jsonl(MWE_DIR / "input-tap-only.jsonl")
    if sha256_file(MWE_DIR / "input-tap-only.jsonl") != PROJECTION_SHA256:
        raise E2EError("input projection hash changed")
    if len(projection) != 100:
        raise E2EError("input projection must contain 100 records")
    unique = read_jsonl(MWE_DIR / "predictions-u-unique.jsonl")
    longest = read_jsonl(MWE_DIR / "predictions-u-longest.jsonl")
    if sha256_file(MWE_DIR / "predictions-u-unique.jsonl") != U_UNIQUE_SHA256:
        raise E2EError("U-UNIQUE hash changed")
    if sha256_file(MWE_DIR / "predictions-u-longest.jsonl") != U_LONGEST_SHA256:
        raise E2EError("U-LONGEST hash changed")
    if len(unique) != 100 or len(longest) != 100:
        raise E2EError("U predictions must contain 100 records")
    projection_by_id = {row["case_id"]: row for row in projection}
    if [row["case_id"] for row in projection] != sorted(projection_by_id):
        raise E2EError("input order")
    if [row["case_id"] for row in unique] != [row["case_id"] for row in projection]:
        raise E2EError("U-UNIQUE order")
    if [row["case_id"] for row in longest] != [row["case_id"] for row in projection]:
        raise E2EError("U-LONGEST order")

    b_predictions = {}
    for method in METHODS:
        folder = "b1" if method in {"native", "html"} else "b2"
        path = B_DIR / f"predictions-{method}.jsonl"
        rows = read_jsonl(path)
        if len(rows) != 120:
            raise E2EError(f"{method}: expected 120 B records")
        tap_only = [row for row in rows if row["input"]["input_mode"] == "tap_only"]
        if len(tap_only) != 100 or [row["case_id"] for row in tap_only] != [row["case_id"] for row in projection]:
            raise E2EError(f"{method}: tap-only alignment")
        b_predictions[method] = {row["case_id"]: row for row in tap_only}

    mt_only_path = B_DIR / "mt-only.jsonl"
    if sha256_file(mt_only_path) != MT_SHA256:
        raise E2EError("B MT-only file hash changed")
    mt_only_rows = read_jsonl(mt_only_path)
    if len(mt_only_rows) != 120:
        raise E2EError("B MT-only record count")
    mt_only = {
        row["case_id"]: row
        for row in mt_only_rows
        if row["case_id"] in projection_by_id
    }
    if set(mt_only) != set(projection_by_id):
        raise E2EError("B MT-only tap-only case set")

    raw_probe_all = read_jsonl(B_DIR / "raw-probe.jsonl")
    raw_probe = {
        row["case_id"]: row
        for row in raw_probe_all
        if row.get("case_id") in projection_by_id
    }
    raw_alignments_all = read_jsonl(B_DIR / "raw-alignments.jsonl")
    raw_alignments = {
        row["case_id"]: row
        for row in raw_alignments_all
        if row["case_id"] in projection_by_id
    }
    if set(raw_probe) != set(projection_by_id):
        raise E2EError("raw probe tap-only case set")
    if set(raw_alignments) != set(projection_by_id):
        raise E2EError("raw alignment tap-only case set")

    return {
        "projection": projection,
        "projection_by_id": projection_by_id,
        "unique": unique,
        "longest": longest,
        "b_predictions": b_predictions,
        "mt_only": mt_only,
        "raw_probe": raw_probe,
        "raw_alignments": raw_alignments,
    }


def source_policy_records(bundle: dict[str, Any]) -> list[dict[str, Any]]:
    projection = bundle["projection"]
    unique = {row["case_id"]: row for row in bundle["unique"]}
    longest = {row["case_id"]: row for row in bundle["longest"]}
    records = []
    for row in projection:
        case_id = row["case_id"]
        records.append(
            {
                "case_id": case_id,
                "policy": "baseline",
                "tap": row["tap"],
                "selected_span": row["tap"],
                "selection_status": "TAP_ONLY",
                "selected_is_tap": True,
                "candidate_status": None,
                "candidate_count": 0,
                "selector": "baseline",
            }
        )
        for policy, source in (("u_unique", unique[case_id]), ("u_longest", longest[case_id])):
            selected = source["selected_span"]
            records.append(
                {
                    "case_id": case_id,
                    "policy": policy,
                    "tap": row["tap"],
                    "selected_span": selected,
                    "selection_status": source["selection_status"],
                    "selected_is_tap": source["selected_is_tap"],
                    "candidate_status": source["candidate_status"],
                    "candidate_count": source["candidate_count"],
                    "selector": source["selector"],
                }
            )
    return records


def check_mt_identity(bundle: dict[str, Any]) -> dict[str, Any]:
    identities = {}
    for case_id, projection_row in bundle["projection_by_id"].items():
        texts = {method: bundle["b_predictions"][method][case_id]["machine_translation"]["text"] for method in METHODS}
        hashes = {method: bundle["b_predictions"][method][case_id]["machine_translation"]["sha256"] for method in METHODS}
        if len(set(texts.values())) != 1 or len(set(hashes.values())) != 1:
            raise E2EError(f"{case_id}: MT differs across B methods")
        mt_only = bundle["mt_only"][case_id]
        if mt_only["mt_text"] != texts["native"] or mt_only["mt_sha256"] != hashes["native"]:
            raise E2EError(f"{case_id}: MT differs from frozen MT-only")
        identities[case_id] = {"text": texts["native"], "sha256": hashes["native"]}
    return identities


def compare_parity(
    b_prediction: dict[str, Any],
    status: str,
    target_span: dict[str, Any] | None,
    primary_translation: str | None,
    abstention_reason: str | None,
) -> dict[str, Any]:
    reasons = []
    if b_prediction["status"] != status:
        reasons.append("status")
    if status == "OK":
        expected = b_prediction["extracted"]["primary"]
        if expected is None or expected["target_en_span"] != target_span:
            reasons.append("target_span")
        if expected is None or expected["translation"] != primary_translation:
            reasons.append("primary")
    else:
        expected_reason = (
            b_prediction.get("raw_output", {}).get("selection_error")
            if b_prediction["alignment"]["method"].startswith("bergamot")
            else b_prediction["alignment"].get("abstention_reason")
        )
        if expected_reason != abstention_reason:
            reasons.append("abstention_reason")
    return {"match": not reasons, "reasons": reasons}
