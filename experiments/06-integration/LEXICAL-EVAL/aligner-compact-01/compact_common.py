#!/usr/bin/env python3
"""Shared paths, frozen-input identity and reference lookups for ALIGNER-COMPACT-01."""

from __future__ import annotations

import hashlib
import json
import sys
from pathlib import Path
from typing import Any

BASE_DIR = Path(__file__).resolve().parent
WORKTREE = BASE_DIR.parents[3]
WORKTREES = BASE_DIR.parents[4]
SIMALIGN_WT = WORKTREES / "simalign-desktop-01"
SIMALIGN_EXP = SIMALIGN_WT / "experiments/06-integration/LEXICAL-EVAL/simalign-desktop-01"
SIMALIGN_SRC = SIMALIGN_EXP / ".simalign-src"
MODEL_DIR = SIMALIGN_EXP / ".model-cache/bert-base-multilingual-cased"
MWE_ARTIFACTS = (
    WORKTREES
    / "mwe-source-unit-01"
    / "experiments/06-integration/LEXICAL-EVAL/mwe-source-unit-01/end-to-end/local-artifacts"
)
BENCHMARK_ARCHIVE = (
    WORKTREES
    / "lexical-generalization-01"
    / "experiments/06-integration/LEXICAL-EVAL/generalization-01/benchmark/handoff/GENERALIZATION-01-B-PREDICTIONS.zip"
)
LOCAL = BASE_DIR / "local-artifacts"
INPUT_BUNDLE = LOCAL / "input-100.jsonl"
INPUT_BUNDLE_SHA256 = "f95b602f15870436ac5995044963b34117129acc51ba5d65638dc6d5ba7b891b"
REFERENCE_DIR = LOCAL / "reference"
FULL_RUN = LOCAL / "runs/full"
TRUNCATED_RUN = LOCAL / "runs/truncated"
ONNX_FP32_RUN = LOCAL / "runs/onnx_fp32"
ONNX_INT8_RUN = LOCAL / "runs/onnx_int8"
TRUNCATED_BUNDLE = LOCAL / "model/truncated-8layer"
ONNX_FP32_MODEL = LOCAL / "model/compacted-8layer-fp32.onnx"
ONNX_INT8_MODEL = LOCAL / "model/compacted-8layer-int8.onnx"

MODEL_SHA256 = "876f584f15ebf14887dec17539c114bb99a032e96b9e72507a51c41e205337fc"
MODEL_WEIGHTS_BYTES = 714290682
MODEL_REVISION = "3f076fdb1ab68d5b2880cb87a0886f315b8146f8"
SIMALIGN_COMMIT = "ca1932a3655e54880f6f92b73c59100c171c31da"
SIMALIGN_TREE = "5f99f17bc68db5d525e960644f6457c21e00f14b"
SIMALIGN_REFERENCE_COMMIT = "993103065936721fb641ab5bf52dd601677c9b40"
SIMALIGN_CORE_SHA256 = "cae79b3120b5dc0e2490993cb8d633549187f3d057bf90f411046900a548d080"
SIMALIGN_ADAPTER_SHA256 = "a10e84234ead87e09cee6a2d879d1149e9bc3f3f7a407690b01324cd721e5603"
PROTOCOL_SHA256 = "dc13a6af27edc212dc70a31235f10732634fae6fbef5ce39782b21427def774c"
MODEL_EVIDENCE_SHA256 = "368428a98d07787bd736a8fc490ceba27eace038c01699cc86acb4685641f684"
REQUIREMENTS_LOCK_SHA256 = "6909eebfeb098155ccf8e23803b4603a4274ff6ddcc167e61ed1a7f4bc76defe"
REFERENCE_ALIGNMENT_INPUT_SHA256 = "8f69d2588934a03b043baca6bde476a091917f3d8391b8db3ad0a921a411c49a"

POLICY_MANIFEST_SHA256 = "b1618374db9b2633732b92205ddd5a620064c0630885b7e5f74ad2be796db113"
PROJECTION_SHA256 = "8652dc300ff19472afa9ea39f645472b5ce67dd7e0122c734c6f0f9cd1b2170d"
U_LONGEST_SHA256 = "1aadd14c569abdf674319e586c4534da470f281388bdd7b669766645e6b37b82"
MT_ONLY_SHA256 = "597930444f1dd237074b18d28813de4c74e248f54fdfe080c09a6cf8ea07435b"
B_ARCHIVE_SHA256 = "686ea1d727c865993dcb9a785c59b209d460e9c895e0b82ce080f0ebb3e8e2e8"
MWE02_R2_ARCHIVE_SHA256 = "96187d424a55b732b4e72ab4b3841e4ab4ca49228e1abbdb1ee563231d158782"

POLICY_MANIFEST = MWE_ARTIFACTS / "source-policy-manifest.jsonl"
PROJECTION = MWE_ARTIFACTS / "mwe/input-tap-only.jsonl"
U_LONGEST = MWE_ARTIFACTS / "mwe/predictions-u-longest.jsonl"
MT_ONLY = MWE_ARTIFACTS / "b/mt-only.jsonl"
B_RAW_ALIGNMENTS = MWE_ARTIFACTS / "b/raw-alignments.jsonl"
MWE_FINAL = MWE_ARTIFACTS / "e2e/final-run1"

ACCEPTED_PREDICTION_FILES = {
    ("argmax", "tap"): (MWE_FINAL / "predictions-argmax-baseline.jsonl", "b282b517393c55ed17a33d6202e5a9c2f315e0d1d06e72bd62e99baf9395b451"),
    ("argmax", "u_longest"): (MWE_FINAL / "predictions-argmax-u_longest.jsonl", "9546c09960408aef2a49d11867ad522398a7273134b9ce14249bb276e7ab11c3"),
    ("itermax", "tap"): (MWE_FINAL / "predictions-itermax-baseline.jsonl", "542578d5d3d8bf4e0022d164a8c7b88053cbeb8bfe8b840036e81b32f2c90b0e"),
    ("itermax", "u_longest"): (MWE_FINAL / "predictions-itermax-u_longest.jsonl", "3ebc2936808cc005ccf82da050744f896e6e5567a0a82662631f28cf037bad6b"),
}

# Aligners are implemented by the accepted SIMALIGN-DESKTOP-01 modules.
if str(SIMALIGN_EXP) not in sys.path:
    sys.path.insert(0, str(SIMALIGN_EXP))
if str(SIMALIGN_SRC) not in sys.path:
    sys.path.insert(0, str(SIMALIGN_SRC))


class CompactError(ValueError):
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
    return json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8")


def read_jsonl(path: Path) -> list[dict[str, Any]]:
    data = path.read_bytes()
    if not data.endswith(b"\n"):
        raise CompactError(f"{path}: missing final newline")
    lines = data.split(b"\n")[:-1]
    if any(not line for line in lines):
        raise CompactError(f"{path}: empty JSONL line")
    return [json.loads(line.decode("utf-8")) for line in lines]


def write_jsonl(path: Path, records: list[dict[str, Any]]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(b"".join(canonical_json(record) + b"\n" for record in records))


def require_hash(path: Path, expected: str, label: str) -> str:
    actual = sha256_file(path)
    if actual != expected:
        raise CompactError(f"{label}: SHA-256 {actual} != {expected}")
    return actual


def check_reference_identity() -> dict[str, Any]:
    checks = {
        "simalign_worktree_commit": SIMALIGN_REFERENCE_COMMIT,
        "simalign_upstream_commit": SIMALIGN_COMMIT,
        "simalign_upstream_tree": SIMALIGN_TREE,
        "mbert_revision": MODEL_REVISION,
        "model_weights_sha256": MODEL_SHA256,
        "model_weights_bytes": MODEL_WEIGHTS_BYTES,
        "simalign_core_sha256": SIMALIGN_CORE_SHA256,
        "simalign_adapter_sha256": SIMALIGN_ADAPTER_SHA256,
        "protocol_sha256": PROTOCOL_SHA256,
        "model_evidence_sha256": MODEL_EVIDENCE_SHA256,
        "requirements_lock_sha256": REQUIREMENTS_LOCK_SHA256,
    }
    for key, path, expected in (
        ("weights", MODEL_DIR / "model.safetensors", MODEL_SHA256),
        ("simalign_core", SIMALIGN_EXP / "simalign_core.py", SIMALIGN_CORE_SHA256),
        ("simalign_adapter", SIMALIGN_EXP / "simalign_adapter.py", SIMALIGN_ADAPTER_SHA256),
        ("protocol", SIMALIGN_EXP / "protocol.json", PROTOCOL_SHA256),
        ("model_evidence", SIMALIGN_EXP / "model-evidence.json", MODEL_EVIDENCE_SHA256),
        ("requirements_lock", SIMALIGN_EXP / "requirements.lock", REQUIREMENTS_LOCK_SHA256),
    ):
        require_hash(path, expected, key)
        checks[f"{key}_bytes"] = path.stat().st_size
    weights = MODEL_DIR / "model.safetensors"
    if weights.stat().st_size != MODEL_WEIGHTS_BYTES:
        raise CompactError("model weights byte size changed")
    return checks


def load_frozen_inputs() -> list[dict[str, Any]]:
    require_hash(POLICY_MANIFEST, POLICY_MANIFEST_SHA256, "policy manifest")
    require_hash(PROJECTION, PROJECTION_SHA256, "tap-only projection")
    require_hash(U_LONGEST, U_LONGEST_SHA256, "U-LONGEST predictions")
    require_hash(MT_ONLY, MT_ONLY_SHA256, "MT-only")
    projection = read_jsonl(PROJECTION)
    longest = read_jsonl(U_LONGEST)
    policies = read_jsonl(POLICY_MANIFEST)
    mt_rows = read_jsonl(MT_ONLY)
    if len(projection) != 100 or len(longest) != 100:
        raise CompactError("expected exactly 100 tap-only/U-LONGEST records")
    if len({row["case_id"] for row in projection}) != 100:
        raise CompactError("input case IDs are not unique")
    if [row["case_id"] for row in projection] != [row["case_id"] for row in longest]:
        raise CompactError("projection and U-LONGEST order differ")
    policy_by_key = {(row["case_id"], row["policy"]): row for row in policies}
    if len(policy_by_key) != 300:
        raise CompactError("policy manifest must contain 300 unique rows")
    longest_by_id = {row["case_id"]: row for row in longest}
    mt_by_id = {row["case_id"]: row for row in mt_rows}
    if len(mt_by_id) != 120:
        raise CompactError("MT-only must contain 120 source records")
    rows = []
    for projection_row in projection:
        case_id = projection_row["case_id"]
        longest_row = longest_by_id[case_id]
        mt_row = mt_by_id.get(case_id)
        if mt_row is None:
            raise CompactError(f"{case_id}: missing frozen MT")
        policy_row = policy_by_key.get((case_id, "u_longest"))
        if policy_row is None:
            raise CompactError(f"{case_id}: missing U-LONGEST policy row")
        if policy_row["tap"] != projection_row["tap"]:
            raise CompactError(f"{case_id}: tap changed in policy manifest")
        if policy_row["selected_span"] != longest_row["selected_span"]:
            raise CompactError(f"{case_id}: U-LONGEST selected span changed")
        selected = policy_row["selected_span"]
        tap = projection_row["tap"]
        if not (
            selected["start_utf16"] <= tap["start_utf16"]
            and selected["end_utf16"] >= tap["end_utf16"]
        ):
            raise CompactError(f"{case_id}: U-LONGEST span does not contain tap")
        if mt_row["sentence"] != projection_row["sentence"]:
            raise CompactError(f"{case_id}: frozen MT belongs to a different sentence")
        if sha256_text(mt_row["mt_text"]) != mt_row["mt_sha256"]:
            raise CompactError(f"{case_id}: MT hash mismatch")
        rows.append(
            {
                "case_id": case_id,
                "sentence": projection_row["sentence"],
                "tap": tap,
                "u_longest_span": selected,
                "mt_text": mt_row["mt_text"],
                "mt_sha256": mt_row["mt_sha256"],
                "sentence_sha256": sha256_text(projection_row["sentence"]),
                "input_projection_sha256": PROJECTION_SHA256,
                "policy_manifest_sha256": POLICY_MANIFEST_SHA256,
                "u_longest_predictions_sha256": U_LONGEST_SHA256,
                "mt_only_sha256": MT_ONLY_SHA256,
            }
        )
    if len(rows) != 100:
        raise CompactError("frozen input construction did not produce 100 rows")
    return rows


def load_accepted_predictions() -> dict[tuple[str, str], dict[str, dict[str, Any]]]:
    result: dict[tuple[str, str], dict[str, dict[str, Any]]] = {}
    for key, (path, expected) in ACCEPTED_PREDICTION_FILES.items():
        require_hash(path, expected, f"accepted {key}")
        rows = read_jsonl(path)
        if len(rows) != 100:
            raise CompactError(f"accepted {key}: expected 100 rows")
        result[key] = {row["case_id"]: row for row in rows}
    return result


def accepted_result(row: dict[str, Any]) -> dict[str, Any]:
    return {
        "status": row["status"],
        "target_en_span": row["target_en_span"],
        "primary_translation": row["primary_translation"],
        "abstention_reason": row["abstention_reason"],
    }


def file_manifest(path: Path) -> dict[str, Any]:
    return {"path": str(path), "bytes": path.stat().st_size, "sha256": sha256_file(path)}
