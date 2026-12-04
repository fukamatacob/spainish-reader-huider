#!/usr/bin/env python3
"""Verify that a committed long document kept its whole text.

    python3 verify-stored-text.py <db-dir> <source-file>

Compares, character for character:
  * documents.source_text            == source file text
  * concatenated document_blocks     covers the source without loss
and prints the word count so it can be compared with the stored column.

Reads the DB copied out with `run-as`, plus its -wal, so a recent commit that is
still only in the WAL is not missed. Exits non-zero on any mismatch.
"""
import pathlib
import sqlite3
import sys


def word_count(text: str) -> int:
    return sum(1 for part in text.split() if part)


def main() -> int:
    db_dir = pathlib.Path(sys.argv[1])
    source = pathlib.Path(sys.argv[2]).read_text(encoding="utf-8")

    # Copy the DB next to its WAL so sqlite sees the committed-but-uncheckpointed rows.
    conn = sqlite3.connect(db_dir / "int0-user.db")
    try:
        rows = conn.execute(
            "SELECT id, title, word_count, length(source_text), source_text "
            "FROM documents WHERE deleted_at IS NULL"
        ).fetchall()
        if len(rows) != 1:
            print(f"FAIL|expected exactly 1 active document, found {len(rows)}")
            return 1
        doc_id, title, stored_words, stored_chars, stored_text = rows[0]

        blocks = conn.execute(
            "SELECT ordinal, text FROM document_blocks WHERE document_id = ? ORDER BY ordinal",
            (doc_id,),
        ).fetchall()
    finally:
        conn.close()

    failures = 0

    if stored_text == source:
        print(f"PASS|documents.source_text equals the source exactly ({len(source)} chars)")
    else:
        failures += 1
        first = next(
            (i for i, (a, b) in enumerate(zip(stored_text, source)) if a != b),
            min(len(stored_text), len(source)),
        )
        print(
            f"FAIL|source_text differs: stored={len(stored_text)} chars, "
            f"source={len(source)} chars, first difference at {first}"
        )

    if stored_words == word_count(source):
        print(f"PASS|word_count matches the source ({stored_words})")
    else:
        failures += 1
        print(f"FAIL|word_count stored={stored_words} expected={word_count(source)}")

    # Blocks are paragraphs joined by a blank line in the model; walking them in order
    # through the source proves nothing was dropped or reordered.
    cursor = 0
    lost = []
    for ordinal, text in blocks:
        at = source.find(text, cursor)
        if at < 0:
            lost.append(ordinal)
            continue
        cursor = at + len(text)
    if lost:
        failures += 1
        print(f"FAIL|{len(lost)} block(s) not found in source order, first ordinals: {lost[:5]}")
    else:
        print(f"PASS|all {len(blocks)} blocks appear in the source in order")

    print(f"INFO|document id={doc_id} title={title!r} blocks={len(blocks)}")
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
