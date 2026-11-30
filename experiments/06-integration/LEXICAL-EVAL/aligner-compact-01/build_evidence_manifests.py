#!/usr/bin/env python3
"""Build original/corrected hash manifests for the evidence correction."""

from __future__ import annotations

import json
from pathlib import Path

from compact_common import BASE_DIR, LOCAL, file_manifest, sha256_file

OUT = LOCAL / "evidence-r1"
ORIGINAL = LOCAL / "runs"
CORRECTED = LOCAL / "corrected/runs"


def tree_manifest(root: Path) -> list[dict]:
    rows = []
    for path in sorted(root.rglob("*")):
        if path.is_file() and "__pycache__" not in path.parts:
            rows.append(file_manifest(path))
    return rows


def rel(path: Path) -> str:
    return str(path.relative_to(BASE_DIR))


def main() -> int:
    OUT.mkdir(parents=True, exist_ok=True)
    original_reports = [
        BASE_DIR / "phase-a-parity.json",
        BASE_DIR / "phase-b-parity.json",
        BASE_DIR / "int8-differences.json",
        BASE_DIR / "repeat-comparison.json",
        BASE_DIR / "resource-measurements.json",
        BASE_DIR / "validation-report.json",
        BASE_DIR / "local-artifacts/phase-a-tensor-differences.jsonl",
        BASE_DIR / "local-artifacts/phase-b-tensor-differences.jsonl",
        BASE_DIR / "local-artifacts/int8-differences.jsonl",
    ]
    original = {
        "schema_version": "aligner-compact-evidence-r1-original-hashes-v1",
        "task": "ALIGNER-COMPACT-01-EVIDENCE-R1",
        "status": "PRESERVED",
        "run_files": tree_manifest(ORIGINAL),
        "reports": [file_manifest(path) for path in original_reports],
        "model_identity": json.loads((OUT / "models-identity.json").read_text(encoding="utf-8")),
    }
    corrected_reports = [
        OUT / "models-identity.json",
        OUT / "comparison-original-vs-corrected.json",
        OUT / "repeat-comparison-corrected.json",
        OUT / "phase-a-parity-corrected.json",
        OUT / "phase-b-parity-corrected.json",
        OUT / "phase-a-tensor-differences-corrected.jsonl",
        OUT / "phase-b-tensor-differences-corrected.jsonl",
        OUT / "validation.json",
        BASE_DIR / "EVIDENCE-R1.md",
        BASE_DIR / "EVIDENCE-R1.json",
        OUT / "GIT-DIFF-EVIDENCE-R1.txt",
        OUT / "GIT-DIFF-STAT.txt",
    ]
    corrected = {
        "schema_version": "aligner-compact-evidence-r1-corrected-hashes-v1",
        "task": "ALIGNER-COMPACT-01-EVIDENCE-R1",
        "status": "CORRECTED",
        "run_files": tree_manifest(CORRECTED),
        "reports": [file_manifest(path) for path in corrected_reports],
    }
    (OUT / "original-hashes.json").write_text(
        json.dumps(original, ensure_ascii=False, sort_keys=True, indent=2) + "\n", encoding="utf-8"
    )
    (OUT / "corrected-hashes.json").write_text(
        json.dumps(corrected, ensure_ascii=False, sort_keys=True, indent=2) + "\n", encoding="utf-8"
    )
    (OUT / "SHA256SUMS-original.txt").write_text(
        "".join(f"{row['sha256']}  {rel(Path(row['path']))}\n" for row in original["run_files"] + original["reports"]),
        encoding="utf-8",
    )
    (OUT / "SHA256SUMS-corrected.txt").write_text(
        "".join(f"{row['sha256']}  {rel(Path(row['path']))}\n" for row in corrected["run_files"] + corrected["reports"]),
        encoding="utf-8",
    )
    print(json.dumps({
        "status": "BUILT",
        "original_files": len(original["run_files"]) + len(original["reports"]),
        "corrected_files": len(corrected["run_files"]) + len(corrected["reports"]),
        "original_manifest": sha256_file(OUT / "original-hashes.json"),
        "corrected_manifest": sha256_file(OUT / "corrected-hashes.json"),
    }, sort_keys=True))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
