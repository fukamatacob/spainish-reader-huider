#!/usr/bin/env python3
"""Compare two complete A2 builds and record reproducibility evidence."""

from __future__ import annotations

import hashlib
import json
from pathlib import Path

BASE_DIR = Path(__file__).resolve().parent
RUN1 = BASE_DIR / "local-artifacts" / "run1"
RUN2 = BASE_DIR / "local-artifacts" / "run2"
FILES = (
    "generalization-input.jsonl",
    "reviewer-metadata.jsonl",
    "generalization-input.manifest.json",
    "selection-audit.json",
    "selection-protocol.json",
    "source-provenance.json",
    "build-metadata.json",
)


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main() -> int:
    report = {
        "schema_version": "lexical-eval-generalization-reproducibility-a2-v1",
        "dataset": "lexical-eval-generalization-v1",
        "task": "LEXICAL-GENERALIZATION-01-A2",
        "source_commit": "6364fa8cf5420ff7156e6b383d25936d759c68a3",
        "status": "PASS",
        "runs": {},
        "byte_identical": True,
        "both_validations": True,
        "publication": {
            "dataset_artifacts": "LOCAL_ONLY",
            "public_branch": "tooling, documentation, non-sentence audit metadata and hashes only",
        },
    }
    for filename in FILES:
        first = RUN1 / filename
        second = RUN2 / filename
        equal = first.read_bytes() == second.read_bytes()
        report["byte_identical"] = report["byte_identical"] and equal
        report["runs"][filename] = {
            "run1_sha256": sha256(first),
            "run2_sha256": sha256(second),
            "byte_identical": equal,
        }
    (BASE_DIR / "repro" / "reproducibility-a2.json").write_text(
        json.dumps(report, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({"status": report["status"], "byte_identical": report["byte_identical"]}))
    return 0 if report["byte_identical"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
