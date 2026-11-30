#!/usr/bin/env python3
"""Compare two blocked build runs and record deterministic output hashes."""

from __future__ import annotations

import hashlib
import json
from pathlib import Path

BASE_DIR = Path(__file__).resolve().parent
FILES = ("selection-audit.json", "selection-protocol.json", "source-provenance.json")


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main() -> int:
    run1 = BASE_DIR / "repro" / "run1"
    run2 = BASE_DIR / "repro" / "run2"
    report = {
        "schema_version": "lexical-eval-generalization-reproducibility-v1",
        "dataset": "lexical-eval-generalization-v1",
        "status": "BLOCKED",
        "builder": "build_generalization.py",
        "runs": {},
        "byte_identical": True,
        "final_input_emitted": (BASE_DIR / "generalization-input.jsonl").exists(),
        "note": (
            "Both runs stop at the same unsatisfiable PRON_OBJECT_REFLEXIVE quota. "
            "No generalization-input.jsonl or reviewer-metadata.jsonl is emitted."
        ),
    }
    for filename in FILES:
        first = run1 / filename
        second = run2 / filename
        equal = first.read_bytes() == second.read_bytes()
        report["byte_identical"] = report["byte_identical"] and equal
        report["runs"][filename] = {
            "run1_sha256": sha256(first),
            "run2_sha256": sha256(second),
            "byte_identical": equal,
        }
    (BASE_DIR / "repro" / "reproducibility.json").write_text(
        json.dumps(report, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({"status": report["status"], "byte_identical": report["byte_identical"]}))
    return 0 if report["byte_identical"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
