# Dictionary source attribution

This experiment reads the existing local PoC 02 research SQLite database in
read-only mode. It does not redistribute the database, dictionary rows,
inventories, candidates or predictions.

## Sources recorded in the database

- **Kaikki / Wiktextract Spanish**
  - URL: <https://kaikki.org/dictionary/Spanish/kaikki.org-dictionary-Spanish.jsonl>
  - Version: enwiktionary dump 2026-10-01; extracted 2026-10-30;
    wiktextract `19f9a3006a405fb7bfb40193dca41c7117a009a5`
  - Licence: CC BY-SA 4.0 + GFDL (Wiktionary text)
  - Licence URL: <https://en.wiktionary.org/wiki/Wiktionary:Copyrights>
  - SHA-256: `336903d1290968d77bd361c620d7d799ad7a7a9bc6ad353ec35954f2e15fbe6f`

- **Doozan Spanish Data `es_allforms.csv`**
  - URL: <https://raw.githubusercontent.com/doozan/spanish_data/8e3d52ebb39217bdb8b3998500c92ddf7dfd519a/es_allforms.csv>
  - Version: data build 2026-11-01; commit
    `8e3d52ebb39217bdb8b3998500c92ddf7dfd519a`
  - Licence: repository CC-BY-4.0; file derived from Wiktionary/FreeLing
  - Licence URL: <https://github.com/doozan/spanish_data/blob/master/LICENSE>
  - SHA-256: `4f7b4204380d90f44363a145369c14eb22e377644316b47c4bf93c67a3db62d4`

The database's own `provenance` table is the authoritative snapshot of these
records. Publication of dictionary-derived records requires separate licence and
publication approval. Only tooling, synthetic tests, documentation, aggregate
metrics, hashes and provenance metadata are public in this checkpoint.
