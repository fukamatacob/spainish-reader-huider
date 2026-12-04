#!/usr/bin/env python3
"""Verify a restored draft snapshot equals the source file.

    python3 verify-snapshot.py <snapshot-json> <source-file>

The snapshot is the file the app writes to noBackupFilesDir/import-draft.json when
the user leaves the editor. Comparing it with the source proves the whole draft was
persisted, not just that some bytes exist.
"""
import json
import pathlib
import sys


def main() -> int:
    snapshot_path = pathlib.Path(sys.argv[1])
    source = pathlib.Path(sys.argv[2]).read_text(encoding="utf-8")

    if not snapshot_path.exists():
        print(f"FAIL|snapshot missing at {snapshot_path}")
        return 1
    raw = snapshot_path.read_text(encoding="utf-8", errors="replace")
    try:
        snapshot = json.loads(raw)
    except json.JSONDecodeError as error:
        print(f"FAIL|snapshot is not valid JSON: {error}")
        return 1

    text = snapshot.get("text", "")
    if text == source:
        print(f"PASS|snapshot text equals the source exactly ({len(source)} chars)")
        return 0

    first = next(
        (i for i, (a, b) in enumerate(zip(text, source)) if a != b),
        min(len(text), len(source)),
    )
    print(
        f"FAIL|snapshot text differs: snapshot={len(text)} chars, "
        f"source={len(source)} chars, first difference at {first}"
    )
    return 1


if __name__ == "__main__":
    sys.exit(main())
