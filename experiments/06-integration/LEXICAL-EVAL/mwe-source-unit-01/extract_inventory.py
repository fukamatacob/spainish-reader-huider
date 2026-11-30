#!/usr/bin/env python3
"""Extract E/F/U dictionary-backed source-span inventories from PoC 02 SQLite."""

from __future__ import annotations

import argparse
import collections
import json
import sqlite3
import time
from pathlib import Path
from typing import Any

from mwe_core import (
    DB_BYTES,
    DB_SHA256,
    MweError,
    canonical_json,
    is_lexical,
    sha256_bytes,
    sha256_file,
    tokenize,
)

BASE_DIR = Path(__file__).resolve().parent
DEFAULT_DB = Path(
    "/Users/gregorymatasov/Open Code Projects/ReaderHuider/worktrees/"
    "poc-02/experiments/02-dictionary/.cache/db/spanish.db"
)

E_SQL = """
SELECT e.id, e.uid, e.phrase, e.normalized_phrase, e.pos, e.source, e.source_key
FROM expressions e
WHERE e.pos IS NOT 'name'
ORDER BY e.id
"""
E_NAME_SQL = "SELECT count(*) FROM expressions WHERE pos IS 'name'"
F_SQL = """
SELECT f.id, f.uid, f.form, f.normalized_form, f.upos, f.lemma, f.source, f.source_key,
       l.id, l.uid, l.lemma, l.upos, l.source,
       s.uid, s.sense_index
FROM forms f
JOIN form_lexemes fl ON fl.form_id = f.id
JOIN lexemes l ON l.id = fl.lexeme_id
JOIN senses s ON s.lexeme_id = l.id
WHERE instr(f.form, ' ') > 0
  AND f.upos IS NOT 'PROPN'
  AND NOT EXISTS (
      SELECT 1 FROM form_lexemes fp JOIN lexemes lp ON lp.id = fp.lexeme_id
      WHERE fp.form_id = f.id AND lp.upos = 'PROPN'
  )
ORDER BY f.id, l.id, s.sense_index
"""
F_PROPER_SQL = """
SELECT count(DISTINCT f.id)
FROM forms f
WHERE instr(f.form, ' ') > 0
  AND (
    f.upos IS 'PROPN'
    OR EXISTS (
      SELECT 1 FROM form_lexemes fp JOIN lexemes lp ON lp.id = fp.lexeme_id
      WHERE fp.form_id = f.id AND lp.upos = 'PROPN'
    )
  )
"""
F_MULTIWORD_SQL = "SELECT count(*) FROM forms WHERE instr(form, ' ') > 0"


def load_db(path: Path) -> sqlite3.Connection:
    if not path.exists():
        raise MweError(f"database missing: {path}")
    if path.stat().st_size != DB_BYTES:
        raise MweError(f"database bytes {path.stat().st_size} != {DB_BYTES}")
    if sha256_file(path) != DB_SHA256:
        raise MweError("database SHA-256 changed")
    conn = sqlite3.connect(f"file:{path}?mode=ro", uri=True)
    conn.execute("PRAGMA query_only=ON")
    return conn


def query(conn: sqlite3.Connection, sql: str, params: tuple = ()) -> list[tuple]:
    return list(conn.execute(sql, params))


def token_key(tokens: list[str]) -> str:
    return "\x1f".join(tokens)


def make_entry(entry_id: str, source_type: str, surface: str, fields: dict[str, Any], tokens: list[str]) -> dict[str, Any]:
    lexical_count = sum(1 for token in tokens if is_lexical(token))
    entry = {
        "entry_id": entry_id,
        "source_type": source_type,
        "surface": surface,
        "tokens": tokens,
        "lexical_token_count": lexical_count,
        **fields,
    }
    return entry


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--db", type=Path, default=DEFAULT_DB)
    parser.add_argument("--out-dir", type=Path, default=BASE_DIR / "local-artifacts" / "inventory")
    args = parser.parse_args()
    out_dir = args.out_dir
    out_dir.mkdir(parents=True, exist_ok=True)

    opened = time.perf_counter()
    conn = load_db(args.db)
    db_open_ms = (time.perf_counter() - opened) * 1000.0

    integrity = conn.execute("PRAGMA integrity_check").fetchone()[0]
    quick = conn.execute("PRAGMA quick_check").fetchone()[0]
    page_count = conn.execute("PRAGMA page_count").fetchone()[0]
    page_size = conn.execute("PRAGMA page_size").fetchone()[0]
    encoding = conn.execute("PRAGMA encoding").fetchone()[0]
    journal = conn.execute("PRAGMA journal_mode").fetchone()[0]
    user_version = conn.execute("PRAGMA user_version").fetchone()[0]
    application_id = conn.execute("PRAGMA application_id").fetchone()[0]
    freelist = conn.execute("PRAGMA freelist_count").fetchone()[0]
    tables = [row[0] for row in query(conn, "SELECT name FROM sqlite_master WHERE type='table' ORDER BY name")]
    indexes = [row[0] for row in query(conn, "SELECT name FROM sqlite_master WHERE type='index' ORDER BY name")]
    table_counts = {}
    for table in tables:
        if table == "sqlite_stat1":
            continue
        table_counts[table] = query(conn, f"SELECT count(*) FROM {table}")[0][0]
    provenance_rows = [
        dict(zip(("source", "url", "version", "retrieved_at", "license", "license_url", "sha256", "bytes", "notes"), row))
        for row in query(conn, "SELECT source,url,version,retrieved_at,license,license_url,sha256,bytes,notes FROM provenance ORDER BY source")
    ]
    manifest_rows = {row[0]: row[1] for row in query(conn, "SELECT key,value FROM manifest ORDER BY key")}

    extraction_start = time.perf_counter()
    e_entries = []
    e_sequences: dict[str, list[dict[str, Any]]] = {}
    e_phrase_mismatch = 0
    e_rows = query(conn, E_SQL)
    expression_tokens = collections.defaultdict(list)
    for expression_id, position, token, normalized in query(
        conn, "SELECT expression_id,position,token,normalized_token FROM expression_tokens ORDER BY expression_id,position"
    ):
        expression_tokens[expression_id].append((token, normalized))
    for expression_id, uid, phrase, normalized_phrase, pos, source, source_key in e_rows:
        tokens = [token.normalized for token in tokenize(phrase)]
        lexical_count = sum(1 for token in tokens if is_lexical(token))
        stored = expression_tokens.get(expression_id, [])
        if [item[0] for item in stored] != [token.surface for token in tokenize(phrase)]:
            e_phrase_mismatch += 1
        if lexical_count < 2:
            continue
        entry = make_entry(
            f"E:{expression_id}",
            "E",
            phrase,
            {
                "expression_id": expression_id,
                "uid": uid,
                "phrase": phrase,
                "normalized_phrase": normalized_phrase,
                "pos": pos,
                "source": source,
                "source_key": source_key,
            },
            tokens,
        )
        e_entries.append(entry)
        e_sequences.setdefault(token_key(tokens), []).append(entry)

    f_entries_by_id: dict[int, dict[str, Any]] = {}
    f_sequences: dict[str, list[dict[str, Any]]] = {}
    f_rows = query(conn, F_SQL)
    for (
        form_id,
        form_uid,
        form,
        normalized_form,
        upos,
        lemma,
        source,
        source_key,
        lexeme_id,
        lexeme_uid,
        lexeme_lemma,
        lexeme_upos,
        lexeme_source,
        sense_uid,
        sense_index,
    ) in f_rows:
        tokens = [token.normalized for token in tokenize(form)]
        lexical_count = sum(1 for token in tokens if is_lexical(token))
        if lexical_count < 2:
            continue
        entry = f_entries_by_id.get(form_id)
        if entry is None:
            entry = make_entry(
                f"F:{form_id}",
                "F",
                form,
                {
                    "form_id": form_id,
                    "uid": form_uid,
                    "form": form,
                    "normalized_form": normalized_form,
                    "upos": upos,
                    "lemma": lemma,
                    "source": source,
                    "source_key": source_key,
                    "lexemes": [],
                    "senses": [],
                },
                tokens,
            )
            f_entries_by_id[form_id] = entry
            f_sequences.setdefault(token_key(tokens), []).append(entry)
        lexemes = entry["lexemes"]
        if not any(item["id"] == lexeme_id for item in lexemes):
            lexemes.append(
                {
                    "id": lexeme_id,
                    "uid": lexeme_uid,
                    "lemma": lexeme_lemma,
                    "upos": lexeme_upos,
                    "source": lexeme_source,
                }
            )
        senses = entry["senses"]
        if not any(item["uid"] == sense_uid for item in senses):
            senses.append({"uid": sense_uid, "sense_index": sense_index, "lexeme_id": lexeme_id})
    f_entries = list(f_entries_by_id.values())
    extraction_ms = (time.perf_counter() - extraction_start) * 1000.0

    e_keys = set(e_sequences)
    f_keys = set(f_sequences)
    u_entries = e_entries + f_entries
    u_sequences: dict[str, list[dict[str, Any]]] = {key: list(value) for key, value in e_sequences.items()}
    for key, value in f_sequences.items():
        u_sequences.setdefault(key, []).extend(value)

    def inventory_stats(entries: list[dict[str, Any]], sequences: dict[str, list[dict[str, Any]]]) -> dict[str, Any]:
        lengths = [len(entry["tokens"]) for entry in entries]
        lexical = [entry["lexical_token_count"] for entry in entries]
        return {
            "entries": len(entries),
            "distinct_sequences": len(sequences),
            "distinct_surfaces": len({entry["surface"] for entry in entries}),
            "max_tokens": max(lengths) if lengths else 0,
            "max_lexical_tokens": max(lexical) if lexical else 0,
            "source_counts": dict(sorted(collections.Counter(entry["source"] for entry in entries).items())),
        }

    e_stats = inventory_stats(e_entries, e_sequences)
    f_stats = inventory_stats(f_entries, f_sequences)
    u_stats = inventory_stats(u_entries, u_sequences)
    f_proper = query(conn, F_PROPER_SQL)[0][0]
    f_multiword = query(conn, F_MULTIWORD_SQL)[0][0]
    e_name = query(conn, E_NAME_SQL)[0][0]

    def dump_inventory(path: Path, entries: list[dict[str, Any]], sequences: dict[str, list[dict[str, Any]]]) -> None:
        entries_sorted = sorted(entries, key=lambda item: item["entry_id"])
        sequence_records = []
        for key in sorted(sequences):
            entries_for = sorted(sequences[key], key=lambda item: item["entry_id"])
            sequence_records.append(
                {
                    "tokens": entries_for[0]["tokens"],
                    "entry_ids": [item["entry_id"] for item in entries_for],
                }
            )
        payload = {
            "schema_version": "mwe-source-inventory-v1",
            "entries": entries_sorted,
            "sequences": sequence_records,
        }
        data = json.dumps(payload, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8")
        path.write_bytes(data)
        return len(data)

    e_bytes = dump_inventory(out_dir / "inventory-E.json", e_entries, e_sequences)
    f_bytes = dump_inventory(out_dir / "inventory-F.json", f_entries, f_sequences)
    u_bytes = dump_inventory(out_dir / "inventory-U.json", u_entries, u_sequences)

    summary = {
        "schema_version": "mwe-source-inventory-summary-v1",
        "task": "MWE-SOURCE-UNIT-01",
        "database": {
            "bytes": DB_BYTES,
            "sha256": DB_SHA256,
            "integrity_check": integrity,
            "quick_check": quick,
            "page_count": page_count,
            "page_size": page_size,
            "encoding": encoding,
            "journal_mode": journal,
            "user_version": user_version,
            "application_id": application_id,
            "freelist_count": freelist,
            "table_counts": dict(sorted(table_counts.items())),
        },
        "inventory": {
            "E": {**e_stats, "serialized_bytes": e_bytes},
            "F": {**f_stats, "serialized_bytes": f_bytes, "multiword_rows": f_multiword, "proper_name_forms_excluded": f_proper},
            "U": {**u_stats, "serialized_bytes": u_bytes},
            "overlap": {
                "E_sequences": len(e_keys),
                "F_sequences": len(f_keys),
                "E_only": len(e_keys - f_keys),
                "F_only": len(f_keys - e_keys),
                "both": len(e_keys & f_keys),
            },
        },
        "filters": {
            "E_proper_name_expressions_excluded": e_name,
            "E_single_lexical_token_excluded": len(e_rows) - len(e_entries),
            "E_expression_phrase_tokenization_mismatch": e_phrase_mismatch,
            "F_proper_name_or_mixed_forms_excluded": f_proper,
            "F_single_lexical_token_excluded": f_multiword - len(f_entries) - f_proper,
        },
        "timing": {
            "db_open_ms": round(db_open_ms, 3),
            "inventory_extraction_ms": round(extraction_ms, 3),
        },
        "queries": {"E": " ".join(E_SQL.split()), "F": " ".join(F_SQL.split())},
    }
    (out_dir / "inventory-summary.json").write_bytes(
        json.dumps(summary, ensure_ascii=False, sort_keys=True, indent=2).encode("utf-8") + b"\n"
    )
    provenance = {
        "schema_version": "mwe-source-dictionary-provenance-v1",
        "task": "MWE-SOURCE-UNIT-01",
        "database_path": str(args.db),
        "database_bytes": DB_BYTES,
        "database_sha256": DB_SHA256,
        "read_only": True,
        "provenance": provenance_rows,
        "manifest": manifest_rows,
        "schema": {
            "tables": tables,
            "indexes": indexes,
            "table_counts": dict(sorted(table_counts.items())),
        },
        "publication": (
            "Database and dictionary-derived inventories are local-only. Public "
            "files contain hashes, aggregate counts and provenance metadata only."
        ),
    }
    (out_dir / "dictionary-provenance.json").write_bytes(
        json.dumps(provenance, ensure_ascii=False, sort_keys=True, indent=2).encode("utf-8") + b"\n"
    )
    schema_audit = {
        "schema_version": "mwe-source-dictionary-schema-audit-v1",
        "task": "MWE-SOURCE-UNIT-01",
        "database_sha256": DB_SHA256,
        "database_bytes": DB_BYTES,
        "integrity_check": integrity,
        "quick_check": quick,
        "page_count": page_count,
        "page_size": page_size,
        "encoding": encoding,
        "journal_mode": journal,
        "query_only": True,
        "tables": tables,
        "indexes": indexes,
        "table_counts": dict(sorted(table_counts.items())),
        "expression_tokens_rows": table_counts.get("expression_tokens"),
        "expressions_rows": table_counts.get("expressions"),
        "forms_rows": table_counts.get("forms"),
        "form_lexemes_rows": table_counts.get("form_lexemes"),
        "lexemes_rows": table_counts.get("lexemes"),
        "senses_rows": table_counts.get("senses"),
        "notes": [
            "The database was opened read-only with PRAGMA query_only=ON.",
            "No dictionary rows or surfaces are included in this audit.",
        ],
    }
    (out_dir / "dictionary-schema-audit.json").write_bytes(
        json.dumps(schema_audit, ensure_ascii=False, sort_keys=True, indent=2).encode("utf-8") + b"\n"
    )
    conn.close()
    print(
        json.dumps(
            {
                "status": "OK",
                "E": e_stats,
                "F": f_stats,
                "U": u_stats,
                "overlap": summary["inventory"]["overlap"],
                "out_dir": str(out_dir),
            },
            ensure_ascii=False,
            sort_keys=True,
        )
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
