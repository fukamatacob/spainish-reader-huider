#!/usr/bin/env python3
"""Deterministic projection of the accepted U inventory for the Android asset.

The input is the accepted inventory-U.json. The output contains one normalized
token sequence per line, sorted and unique. Normalization is exactly the
accepted Python contract: NFC + str.casefold(), tokens joined by one ASCII
space. No language-specific substitutions are applied.
"""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--source", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--manifest", type=Path, required=True)
    args = parser.parse_args()

    source_bytes = args.source.read_bytes()
    data = json.loads(source_bytes.decode("utf-8"))
    if data.get("schema_version") != "mwe-source-inventory-v1":
        raise SystemExit("unexpected inventory schema")

    sequences = sorted({" ".join(entry["tokens"]) for entry in data["sequences"]})
    payload = ("\n".join(sequences) + "\n").encode("utf-8")
    args.out.write_bytes(payload)
    manifest = {
        "schema_version": "android-diagnostic-inventory-projection-v1",
        "source": args.source.name,
        "source_sha256": hashlib.sha256(source_bytes).hexdigest(),
        "source_bytes": len(source_bytes),
        "sequences": len(sequences),
        "max_tokens": max(len(entry.split(" ")) for entry in sequences),
        "format": "sorted normalized token sequences, one per line",
        "normalization": "Unicode NFC + Python str.casefold; single ASCII space separator",
        "algorithm": "sorted unique token sequence projection; no language-specific rules",
        "sha256": hashlib.sha256(payload).hexdigest(),
    }
    args.manifest.write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"sequences": len(sequences), "sha256": manifest["sha256"]}))


if __name__ == "__main__":
    main()
