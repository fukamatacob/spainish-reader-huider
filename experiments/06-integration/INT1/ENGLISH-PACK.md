# INT1 — real PoC 02 English pack (C prototype)

**Status:** internal C prototype only. Derived from PoC 02 variant A, which was
opened read-only. Not a distribution artifact; licences/provenance unresolved.

## Contents

Selection and its corpus bias are documented in
[PACK-SELECTION.md](PACK-SELECTION.md).

- Build: [research/build_english_pack.py](research/build_english_pack.py)
- Pack: `int1-english-pack.tsv` (ignored by Git; not committed), about **14 MB**
- Expressions: `int1-english-expressions.tsv` (ignored; **9,023** rows), about
  **1.3 MB**
- Selected forms: **19,774** (corpus/holdout targets + top 20,000 frequency
  forms)
- Meaning rows: **80,244**
- Source/version/licence fields per row: `poc02`, `poc02-v0`, `unresolved`

The pack uses real form/lemma/POS/source-sense/region/frequency data. It does not
use a synthetic vocabulary. Gloss selection filters meta/technical rows and
shortens explanatory parentheticals while preserving semantic continuations such
as `but (rather)` → `but rather`. Long definitions are not invented.

The expression file combines:

1. real multiword forms whose tokens include a corpus content target, joined to
   their real senses (for example `me di cuenta`, `echo de menos`,
   `tengo ganas`, `de repente`, `en vez de`);
2. the real PoC 02 `expressions` table.

Proper-noun expressions are excluded. A trailing `de` also accepts the real
Spanish contraction `del` (`a pesar del frío`, `en vez del tren`). Surface variants
that are absent from these records are not synthesized; this is why `hace falta`
stays unresolved even though `hacer falta` exists.

## Source metadata carried into the pack

- `sense_index` and `lexeme_uid` — source sense order and homograph identity;
- `frequency_lemma` / `frequency_pos` — the source frequency table's dominant
  analysis for the surface form;
- `region`, `tags`, `source_id`, `source_version`, `license_id`.

The Kotlin reader folds accents for lookup because the same source stores both
`cómo` and `como`, `está` and `esta`. The pack itself preserves source spellings.

## Integration

- `AppContainer` loads the English pack/expressions when present.
- `DelimitedLanguagePack` parses real rows and the source metadata.
- `DelimitedExpressionIndex` parses the real expression rows; matching is
  head-based and longest-match.
- `ReaderController` uses the English `LanguageCore` path; the current v1 User DB
  contract stores the pack version and displayed gloss, not per-meaning
  provenance.
- `ReaderScreen` renders the English translation and a minimal amber learning
  highlight for committed resolved events.

## Current selector result

[results/english-pack-audit.txt](results/english-pack-audit.txt) (real pack +
100 contexts):

`candidateRecall=93 candidateRecallStrict=88 resolved=87 correctResolved=87 wrongResolved=0 ambiguous=13 missing=0 precision=1.0`

Strict source-form agreement is 82/87; five results have correct English meaning
but a different lemma/POS label (`no`×2, `sí`×2, `muy`). See
[CHECKPOINT-C-EN.md](CHECKPOINT-C-EN.md).

## Source / packaging

- PoC 02 variant A modified? No (read-only).
- Data committed? No; assets are ignored.
- Distribution? Not approved; mixed source licences unresolved.
- SQLite optimization? Not attempted; measure Android needs before deciding.
- The full 2.16 GB DB is not packaged; the C subset is a real-data prototype,
  not the final ordinary-text dictionary.
