# MWE-SOURCE-UNIT-01 — report

**Status:** READY FOR INDEPENDENT MWE REVIEW

- Base: `0e148bdc80c9ad2f74916a877682333b2f9d7577` / tree
  `2be3757ad17a6743ad7d1c6d1761614be1218f1c`
- Branch/worktree: `research/mwe-source-unit-01` / `mwe-source-unit-01`
- Database: PoC 02 research SQLite (2,159,194,112 B,
  SHA-256 `07bf8e49d6d8169877adc12de90af53d80174acad615fc761844c2d2811aedc9`),
  opened read-only; `integrity_check=ok`, `quick_check=ok`.
- Input: 100 tap-only records, projection SHA-256
  `8652dc300ff19472afa9ea39f645472b5ce67dd7e0122c734c6f0f9cd1b2170d`
  (source A2 hash `50b2cacd…`).
- No MT, SimAlign, alignment, dictionary fallback, Android or gold access.

## 1. Inventory

| Config | Entries | Distinct sequences | Distinct surfaces | Max tokens | Max lexical tokens | Serialized bytes |
|---|---:|---:|---:|---:|---:|---:|
| E | 4,029 | 4,001 | 4,001 | 16 | 15 | 1,778,801 |
| F | 132,154 | 92,340 | 92,388 | 16 | 15 | 89,641,805 |
| U | 136,183 | 92,365 | 92,414 | 16 | 15 | 91,212,903 |

- E/F overlap: 3,976 sequences; E-only 25; F-only 88,364.
- E source: Kaikki expressions.
- F sources: 57,857 Doozan form entries and 74,297 Kaikki form entries.
- Explicit proper-name exclusions: 2 E expressions (`pos='name'`), 1,471 F
  forms (PROPN form or linked PROPN lexeme).
- Single-lexical-token exclusions: 105 E, 4,757 F.
- No artificial maximum length was imposed; the observed maximum is 16 tokens.
- F includes source-backed multiword inflectional sequences as well as lexical
  expressions; this is a property of the selected form inventory, not a
  linguistic acceptance judgment.
- `expression_tokens` differs from re-tokenization of `expressions.phrase` on
  145 rows; matching uses the frozen tokenizer contract on the source phrase,
  as required. The mismatch is preserved as a limitation/evidence count.

## 2. Candidate generation

| Config | NO_CANDIDATE | UNIQUE | MULTIPLE | Candidates total | Max per case | Mean per case |
|---|---:|---:|---:|---:|---:|---:|
| E | 98 | 2 | 0 | 2 | 1 | 0.02 |
| F | 75 | 21 | 4 | 29 | 2 | 0.29 |
| U | 75 | 21 | 4 | 29 | 2 | 0.29 |

- Every candidate is a complete dictionary-backed token sequence containing the
  full tapped token.
- No accent folding, contraction expansion, lemmatization, token insertion,
  token deletion, arbitrary substring matching or manual MWE list was used.
- Nested, overlapping and repeated occurrences are included.
- Identical spans are deduplicated while all source entries remain in evidence.
- Optimized trie and exhaustive reference matching agree on all 100 records for
  E, F and U.

## 3. Selection baselines

| Selection file | EXPRESSION_SELECTED | AMBIGUOUS | TAP_ONLY |
|---|---:|---:|---:|
| E-UNIQUE | 2 | 0 | 98 |
| E-LONGEST | 2 | 0 | 98 |
| F-UNIQUE | 21 | 4 | 75 |
| F-LONGEST | 23 | 2 | 75 |
| U-UNIQUE | 21 | 4 | 75 |
| U-LONGEST | 23 | 2 | 75 |

- UNIQUE and LONGEST are deterministic, with tap-only fallback for no candidate
  and ambiguity for multiple distinct spans.
- LONGEST tie handling returns ambiguity; it does not use dictionary order,
  frequency, glosses or context.
- No confidence score is assigned.

## 4. Resource measurements (run 1)

| Measurement | Value |
|---|---:|
| Database open/identity | 1,556.163 ms |
| Inventory extraction | 4,290.708 ms |
| Index build E / F / U | 37.830 / 1,462.395 / 1,471.989 ms |
| Index memory peak E / F / U | 3.31 / 60.58 / 60.59 MB (tracemalloc) |
| Serialized inventory E / F / U | 1.78 / 89.64 / 91.21 MB |
| Tokenization p50/p95 | 0.0437 / 0.0706 ms |
| Candidate generation p50/p95 E | 0.0484 / 0.0783 ms |
| Candidate generation p50/p95 F | 0.0527 / 0.0871 ms |
| Candidate generation p50/p95 U | 0.0527 / 0.0839 ms |
| Selection p50 E/F/U (UNIQUE) | ~0.0003 ms |
| Selection p50 E/F/U (LONGEST) | ~0.0002–0.0003 ms |
| Peak process RSS run1 / run2 | 1,246,640 / 1,266,192 KiB |

Timing excludes MT/alignment (none). Candidate generation includes one shared
sentence tokenization plus matching; tokenization is reported separately. The
peak RSS includes all three loaded inventories/indexes and is not an Android or
production measurement.

## 5. Validation and reproducibility

- 100 tap-only records per configuration; six prediction files with 100 records
  each (600 total); three candidate evidence files with 100 records each.
- Input projection hash, DB hash, integrity, provenance, UTF-16 bounds,
  combining/surrogate boundaries, tap containment, dictionary-exact sequences,
  deduplication, statuses, selectors and provenance checked.
- 15 synthetic tests pass, including nesting, overlap, ambiguity, punctuation,
  case, accents/ñ, supplementary code points, false substrings, duplicate
  entries, malformed offsets and changed input hash.
- Two runs: inventory, candidate evidence, selection files and semantic outputs
  identical after excluding documented timing/memory fields.
- Validation run1: PASS; validation run2: PASS.
- Evidence: `evidence/`, `logs/`, `local-artifacts/repeat-comparison.json`.

## 6. Limitations

- Candidate availability is not linguistic correctness.
- The E inventory is small relative to the source corpus; F is dominated by
  inflectional multiword forms and contains annotation artifacts from the
  dictionary sources.
- The F selection of multiword forms was not linguistically curated; proper-name
  exclusion is the only explicit semantic exclusion.
- No maximum length was invented; 16 is the observed inventory maximum.
- No independent human gold, accuracy, precision/recall or false-positive rate is
  claimed here.
- Desktop macOS arm64 only; no Android latency or memory claim.
- Dictionary-derived files remain local-only until licence/publication approval.

**STOP — READY FOR INDEPENDENT MWE REVIEW.**
