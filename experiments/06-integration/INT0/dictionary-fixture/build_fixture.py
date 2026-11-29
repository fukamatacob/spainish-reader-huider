#!/usr/bin/env python3
"""Build the small, original CC0 INT0 dictionary fixture.

No Wiktionary/Kaikki/Doozan rows are used. The TSV is owned project data and is
licensed CC0-1.0. The output is intentionally tiny and is not a full dictionary.
"""
from __future__ import annotations

import hashlib
import json
import sqlite3
import unicodedata
from pathlib import Path

ROOT = Path(__file__).resolve().parent
OUT = ROOT.parent / "core" / "src" / "main" / "assets" / "int0-dictionary-v1.db"
MANIFEST = ROOT / "manifest.json"
VERSION = "int0-dict-v1"
FIXTURE_VERSION = "cc0-fixture-v1"


def normalize(value: str) -> str:
    return unicodedata.normalize("NFC", value).lower()


def main() -> None:
    rows = []
    for line in (ROOT / "words.tsv").read_text(encoding="utf-8").splitlines()[1:]:
        if not line.strip():
            continue
        fields = line.split("\t")
        if len(fields) != 8:
            raise SystemExit(f"bad TSV row: {line!r}")
        form_uid, form, lemma, pos, upos, lexeme_uid, sense_uid, gloss = fields
        rows.append((form_uid, form, normalize(form), normalize(lemma), lemma, pos, upos,
                     lexeme_uid, sense_uid, gloss, VERSION))
    rows.sort(key=lambda item: item[0])

    OUT.parent.mkdir(parents=True, exist_ok=True)
    if OUT.exists():
        OUT.unlink()
    db = sqlite3.connect(OUT)
    db.executescript("""
        PRAGMA journal_mode=DELETE;
        PRAGMA foreign_keys=ON;
        CREATE TABLE entries (
            form_uid TEXT PRIMARY KEY NOT NULL,
            form TEXT NOT NULL,
            normalized_form TEXT NOT NULL,
            normalized_lemma TEXT NOT NULL,
            lemma TEXT NOT NULL,
            pos TEXT NOT NULL,
            upos TEXT NOT NULL,
            lexeme_uid TEXT NOT NULL,
            sense_uid TEXT NOT NULL,
            gloss TEXT NOT NULL,
            dictionary_version TEXT NOT NULL
        );
        CREATE INDEX idx_entries_normalized_form ON entries(normalized_form);
        CREATE INDEX idx_entries_normalized_lemma ON entries(normalized_lemma);
        CREATE TABLE metadata (key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL);
    """)
    db.executemany(
        "INSERT INTO entries(form_uid, form, normalized_form, normalized_lemma, lemma, pos, "
        "upos, lexeme_uid, sense_uid, gloss, dictionary_version) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
        rows,
    )
    db.executemany("INSERT INTO metadata(key,value) VALUES (?,?)", [
        ("dictionary_version", VERSION),
        ("fixture_version", FIXTURE_VERSION),
        ("license", "CC0-1.0"),
        ("source", "original hand-authored INT0 fixture; no third-party dictionary rows"),
    ])
    db.commit()
    db.execute("VACUUM")
    db.close()

    digest = hashlib.sha256(OUT.read_bytes()).hexdigest()
    manifest = {
        "dictionary_version": VERSION,
        "fixture_version": FIXTURE_VERSION,
        "license": "CC0-1.0",
        "source": "original hand-authored INT0 fixture; no Kaikki/Doozan/Wiktionary rows",
        "normalizer": "nfc-lower-v1",
        "rows": len(rows),
        "bytes": OUT.stat().st_size,
        "sha256": digest,
        "positive_fixture": "words.tsv",
        "negative_fixture": "negative.tsv (guagua is intentionally absent)",
    }
    MANIFEST.write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(manifest, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
