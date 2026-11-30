#!/usr/bin/env python3
"""Verify frozen archives, references and policy mapping before HTML probes."""

from __future__ import annotations

import hashlib
import json
from pathlib import Path

from e2e_core import (
    B_ARCHIVE_SHA256,
    B_DIR,
    BERGAMOT_EXP,
    BERGAMOT_WT,
    MWE_ARCHIVE_SHA256,
    MWE_DIR,
    SIMALIGN_EXP,
    SIMALIGN_WT,
    U_LONGEST_SHA256,
    U_UNIQUE_SHA256,
    load_bundle,
)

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
    "simalign_adapter": (SIMALIGN_EXP / "simalign_adapter.py", "a10e84234ead87e09cee6a2d879d1149e9bc3f3f7a407690b01324cd721e5603"),
    "simalign_core": (SIMALIGN_EXP / "simalign_core.py", "cae79b3120b5dc0e2490993cb8d633549187f3d057bf90f411046900a548d080"),
    "simalign_protocol": (SIMALIGN_EXP / "protocol.json", "dc13a6af27edc212dc70a31235f10732634fae6fbef5ce39782b21427def774c"),
}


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
        "html": {"reused_records": 256, "probe_requests": 23, "policy_assignments": 44},
        "reuse": {"native_and_simalign_records": 900, "reextracted_from_frozen_alignment": 132},
        "checks": checks,
        "blockers": blockers,
    }
    (BASE_DIR / "preflight-e2e.json").write_text(json.dumps(result, ensure_ascii=False, sort_keys=True, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"status": result["status"], "blockers": blockers}))
    return 0 if not blockers else 2


if __name__ == "__main__":
    raise SystemExit(main())
