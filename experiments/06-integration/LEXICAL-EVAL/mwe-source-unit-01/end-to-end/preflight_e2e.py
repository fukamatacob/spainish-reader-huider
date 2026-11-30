#!/usr/bin/env python3
"""Verify frozen archives, references and policy mapping before HTML probes."""

from __future__ import annotations

import hashlib
import json
from pathlib import Path

from e2e_core import (
    B_ARCHIVE_SHA256,
    BERGAMOT_EXP,
    BERGAMOT_WT,
    MWE_ARCHIVE_SHA256,
    MWE_DIR,
    SIMALIGN_EXP,
    SIMALIGN_WT,
    U_LONGEST_SHA256,
    U_UNIQUE_SHA256,
    load_bundle,
    read_jsonl,
)
from mwe_core import check_span

BASE_DIR = Path(__file__).resolve().parent
MWE_ARCHIVE = BASE_DIR.parent / "handoff" / "MWE-SOURCE-UNIT-01.zip"
B_ARCHIVE = (
    BASE_DIR.parents[5]
    / "lexical-generalization-01"
    / "experiments/06-integration/LEXICAL-EVAL/generalization-01/benchmark/handoff/GENERALIZATION-01-B-PREDICTIONS.zip"
)
EXPECTED = {
    "bergamot_adapter": (BERGAMOT_EXP / "run_bergamot.py", "15042fb756cb5d49c17be0862c3b15c03786d9f2b2c25d28d3d3441e9a330ec1"),
    "bergamot_probe": (BERGAMOT_EXP / "bergamot_probe.cpp", "97508f7a97f1ae04571f76cce4a4db6bbc7b7551d802a60e0dd22ea44f31564f"),
    "bergamot_config": (BERGAMOT_EXP / "config.yml", "c4e1236fa6e936350c3f4a47c20ac76cb82a2a185a323c0c1ce063f79eee7b1f"),
    "bergamot_model": (BERGAMOT_WT / ".bergamot-model/model.esen.intgemm.alphas.bin", "4aed7734152ae0045d1a69ae49c86cfda18f53c61f90e95e1d1de1c7c7c3b033"),
    "bergamot_vocab": (BERGAMOT_WT / ".bergamot-model/vocab.esen.spm", "5ae254fa9b15aa182e70fd2a6186b1333c63a29a48043a9224c6aa4fcac058ad"),
    "bergamot_shortlist": (BERGAMOT_WT / ".bergamot-model/lex.50.50.esen.s2t.bin", "e2610211d3b9577d012638fe7e7e74ed7b4b708ce96b9e792e67c282a6492daa"),
    "simalign_adapter": (SIMALIGN_EXP / "simalign_adapter.py", "a10e84234ead87e09cee6a2d879d1149e9bc3f3f7a407690b01324cd721e5603"),
    "simalign_core": (SIMALIGN_EXP / "simalign_core.py", "cae79b3120b5dc0e2490993cb8d633549187f3d057bf90f411046900a548d080"),
    "simalign_protocol": (SIMALIGN_EXP / "protocol.json", "dc13a6af27edc212dc70a31235f10732634fae6fbef5ce39782b21427def774c"),
}


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sha(p: Path) -> str:
    return hashlib.sha256(p.read_bytes()).hexdigest()


def main() -> int:
    blockers = []
    checks = {}
    for path, expected in ((MWE_ARCHIVE, MWE_ARCHIVE_SHA256), (B_ARCHIVE, B_ARCHIVE_SHA256)):
        if not path.exists():
            blockers.append(f"missing archive {path}")
        elif sha(path) != expected:
            blockers.append(f"archive hash {path}")
        checks[path.name] = {"sha256": sha(path) if path.exists() else None, "bytes": path.stat().st_size if path.exists() else None}
    for name, (path, expected) in EXPECTED.items():
        actual = sha(path) if path.exists() else None
        checks[name] = {"path": str(path), "sha256": actual, "expected": expected}
        if actual != expected:
            blockers.append(f"{name} hash")
    bundle = load_bundle()
    if sha(MWE_DIR / "predictions-u-unique.jsonl") != U_UNIQUE_SHA256:
        blockers.append("U-UNIQUE hash")
    if sha(MWE_DIR / "predictions-u-longest.jsonl") != U_LONGEST_SHA256:
        blockers.append("U-LONGEST hash")
    parity = json.loads((BASE_DIR / "baseline-parity.json").read_text(encoding="utf-8"))
    if parity.get("status") != "PASS" or parity.get("matched") != 400:
        blockers.append("baseline parity")
    policy = json.loads((BASE_DIR / "source-policy-summary.json").read_text(encoding="utf-8"))
    if policy.get("expanded_u_unique") != 21 or policy.get("expanded_u_longest") != 23:
        blockers.append("expanded policy counts")
    if policy.get("unique_changed_case_span_combinations") != 23:
        blockers.append("changed span combinations")
    build = json.loads((BASE_DIR / "local-artifacts/e2e/build-summary.json").read_text(encoding="utf-8"))
    if build.get("html_probe_requests") != 23:
        blockers.append("HTML request count")
    request_path = BASE_DIR / "local-artifacts/e2e/html-probe-requests.json"
    requests = json.loads(request_path.read_text(encoding="utf-8"))
    request_hash = sha(request_path)
    expected_request_hash = build.get("outputs", {}).get("html-probe-requests.json")
    if request_hash != expected_request_hash:
        blockers.append("HTML request file hash changed")
    if len(requests) != 23:
        blockers.append("HTML request content count")
    policy_manifest = read_jsonl(BASE_DIR / "local-artifacts/source-policy-manifest.jsonl")
    policy_by_key = {(row["case_id"], row["policy"]): row for row in policy_manifest}
    changed = {}
    for row in policy_manifest:
        if row["policy"] in {"u_unique", "u_longest"} and not row["selected_is_tap"]:
            key = (row["case_id"], row["selected_span"]["start_utf16"], row["selected_span"]["end_utf16"])
            changed.setdefault(key, []).append(row["policy"])
    seen = set()
    policy_assignments = 0
    request_validation_errors = []
    for request in requests:
        required = {"case_id", "selected_span", "tap", "source_start_utf8", "source_end_utf8", "sentence_sha256", "mt_text_sha256", "policies"}
        if set(request) != required:
            request_validation_errors.append("request fields")
            continue
        case_id = request["case_id"]
        if case_id not in bundle["projection_by_id"]:
            request_validation_errors.append(f"{case_id}: unknown case")
            continue
        projection = bundle["projection_by_id"][case_id]
        selected = request["selected_span"]
        check_span(projection["sentence"], selected, f"{case_id}: request span")
        if request["tap"] != projection["tap"]:
            request_validation_errors.append(f"{case_id}: request tap")
        if not (
            selected["start_utf16"] <= projection["tap"]["start_utf16"]
            and selected["end_utf16"] >= projection["tap"]["end_utf16"]
        ):
            request_validation_errors.append(f"{case_id}: tap containment")
        key = (case_id, selected["start_utf16"], selected["end_utf16"])
        if key in seen:
            request_validation_errors.append(f"{case_id}: duplicate request key")
        seen.add(key)
        if key not in changed:
            request_validation_errors.append(f"{case_id}: request not a changed policy span")
            continue
        if sorted(request["policies"]) != sorted(changed[key]):
            request_validation_errors.append(f"{case_id}: request policy list")
        policy_assignments += len(request["policies"])
        for policy_name in request["policies"]:
            row = policy_by_key.get((case_id, policy_name))
            if row is None or row["selected_span"] != selected:
                request_validation_errors.append(f"{case_id}/{policy_name}: policy span mismatch")
        sentence_bytes = projection["sentence"].encode("utf-16-le")
        start_cp = sentence_bytes[: selected["start_utf16"] * 2].decode("utf-16-le")
        end_cp = sentence_bytes[: selected["end_utf16"] * 2].decode("utf-16-le")
        expected_start = len(start_cp.encode("utf-8"))
        expected_end = len(end_cp.encode("utf-8"))
        if request["source_start_utf8"] != expected_start or request["source_end_utf8"] != expected_end:
            request_validation_errors.append(f"{case_id}: request byte offsets")
        if request["sentence_sha256"] != sha256_bytes(projection["sentence"].encode("utf-8")):
            request_validation_errors.append(f"{case_id}: request sentence hash")
        if request["mt_text_sha256"] != bundle["mt_only"][case_id]["mt_sha256"]:
            request_validation_errors.append(f"{case_id}: request MT hash")
    if seen != set(changed):
        request_validation_errors.append("changed policy spans not exactly covered")
    if policy_assignments != 44:
        request_validation_errors.append(f"policy assignments {policy_assignments} != 44")
    if request_validation_errors:
        blockers.extend(f"HTML request: {item}" for item in request_validation_errors)
    checks["html_probe_requests"] = {
        "path": str(request_path),
        "sha256": request_hash,
        "expected_sha256": expected_request_hash,
        "count": len(requests),
        "policy_assignments": policy_assignments,
        "validation_errors": request_validation_errors,
    }
    result = {
        "schema_version": "mwe-e2e-preflight-v1",
        "task": "MWE-SOURCE-UNIT-02",
        "status": "READY_FOR_HTML_PROBES" if not blockers else "BLOCKED",
        "inference_run": False,
        "input_projection_sha256": bundle and "8652dc300ff19472afa9ea39f645472b5ce67dd7e0122c734c6f0f9cd1b2170d",
        "mwe_archive_sha256": MWE_ARCHIVE_SHA256,
        "b_archive_sha256": B_ARCHIVE_SHA256,
        "u_unique_sha256": U_UNIQUE_SHA256,
        "u_longest_sha256": U_LONGEST_SHA256,
        "baseline_parity": {"attempted": 400, "matched": 400},
        "source_policy": {
            "expanded_u_unique": 21,
            "expanded_u_longest": 23,
            "unique_changed_case_span_combinations": 23,
            "manifest_sha256": policy["manifest_sha256"],
        },
        "html": {
            "reused_records": 256,
            "probe_requests": len(requests),
            "policy_assignments": policy_assignments,
            "request_sha256": request_hash,
            "request_validation": "PASS" if not request_validation_errors else "FAIL",
        },
        "reuse": {"native_and_simalign_records": 900, "reextracted_from_frozen_alignment": 132},
        "checks": checks,
        "blockers": blockers,
    }
    (BASE_DIR / "preflight-e2e.json").write_text(json.dumps(result, ensure_ascii=False, sort_keys=True, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"status": result["status"], "blockers": blockers}))
    return 0 if not blockers else 2


if __name__ == "__main__":
    raise SystemExit(main())
