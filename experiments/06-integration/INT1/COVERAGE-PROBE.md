# INT1 — preliminary source coverage probe

> **Language-direction note (SPEC v0.22):** the Russian-primary experiment is
> withdrawn from INT1. The product requirement is Spanish → English. This file
> is preserved as historical INT1 work until the English B2 plan replaces it.

**Status:** research-only, preliminary. This is **not** WSD, translation-quality
acceptance, or a claim that the dictionary works. The corpus labels are agent
drafts and not yet independently reviewed.

Tool: [research/coverage_probe.py](research/coverage_probe.py). It performs an
exact/normalized gloss probe against FreeDict, Kaikki and PoC 02 form data; it
does not perform translation, inflection generation or sense disambiguation.

## Inputs

- Fixed corpus: **100** items, **33** priority-review cases.
- FreeDict `spa-rus` `2025.11.23` (11,982 headwords).
- Kaikki Russian Wiktionary Spanish extract (dump 2026-11-01, 16,677 entries,
  21,464 senses; 20,870 with Russian glosses).
- PoC 02 variant A, read-only, form lookup.

## Corrected preliminary counts

An earlier probe reported FreeDict lemma 13/100 and PoC form 67/100. That was a
**probe-normalization error**, not a regression in the dictionary or app: the
corpus uses `NOUN`/`VERB`/`ADJ`/`ADP`/... while FreeDict uses `n`/`v`/`adj`/`prep`
and PoC 02 uses lowercase `upos`. After mapping both to POS families:

| Signal | Count / 100 |
|---|---:|
| FreeDict lemma present | 64 |
| FreeDict form present | 47 |
| FreeDict expected gloss exact | 29 |
| Kaikki lemma present | 77 |
| Kaikki form present | 73 |
| Kaikki expected gloss exact | 47 |
| PoC 02 form maps to expected lemma | 84 |
| PoC 02 form maps to expected lemma/POS | 80 |
| FreeDict **or** Kaikki expected gloss | 49 |
| Priority items with expected gloss in either | 16 / 33 |

By category:

| Category | Items | Exact expected gloss (FD+KK) | Kaikki lemma | PoC form lemma/POS |
|---|---:|---:|---:|---:|
| `ambiguity_context` | 15 | 10 | 15 | 15 |
| `expression` | 15 | 4 | 5 | 0 |
| `general` | 10 | 8 | 9 | 9 |
| `inflection` | 21 | 0 | 21 | 21 |
| `negation_function` | 23 | 23 | 21 | 19 |
| `regional` | 16 | 4 | 6 | 16 |

## Why A2 99.12% and the new 80/100 are not the same metric

The old A2 figure is **token-level**: 226 of 228 A2 normal-corpus tokens had the
gold **lemma** somewhere in the full PoC 02 candidate list. It does not require
POS, a Russian meaning, a contextual sense, or an expression.

The same PoC 02 `lookup` run on the INT1 corpus gives:

| Metric | A2 normal | INT1 corpus |
|---|---:|---:|
| Items/tokens | 228 | 100 |
| Gold lemma anywhere in candidates | 226 (99.12%) | 84 (84%) |
| Gold lemma + POS anywhere | 224 (98.25%) | 80 (80%) |
| Exact form row | 147 (64.5%) | 63 (63%) |
| Form-table lemma | 222 (97.4%) | 84 (84%) |
| Form-table lemma + POS | 211 (92.5%) | 80 (80%) |

The corpus is deliberately targeted, not ordinary A2 running text:

- 15 **expressions** (`darse cuenta de`, `echar de menos`, ...) have no
  single-token form→lemma/POS match;
- 16 regional items include `guagua`, `chamba`, `palta`, etc.;
- `no`/`sí`/`muy` are closed-class items where the gold lemma/POS is not the
  top source analysis.

Excluding the 15 expressions, the INT1 result is **80/85 ≈ 94.1%** for
lemma+POS; the remaining misses are `no`×2, `sí`×2 and `muy`. This is much closer
to the A2 result. The difference is primarily **corpus composition and metric
strictness**, not proof of an implementation bug.

## Why FreeDict lemma 64 but exact gloss only 29

`lemma present` only means the FreeDict headword/sense exists. `expected gloss
exact` additionally requires the expected Russian string (or a normalized
substring) to be present. It is not monotonic and is stricter:

- FreeDict may have `venir` → `приходить/приезжать`, while the contextual label
  is `пришёл`;
- synonyms and aspect/tense forms differ;
- FreeDict may have a form entry rather than the lemma/POS pair;
- some expected labels are our provisional wording, not a source gloss.

So 29 exact matches are a **translation-shape/sense gap**, while 64 lemma
presence is the correct availability signal. Neither is a final quality score.

## What this means

1. **Kaikki has good Spanish lemma coverage** (77/100, 21/21 inflection lemmas),
   but the gloss is usually the lemma meaning (`есть`, `приходить`), not the
   inflected contextual form (`съел`, `пришёл`). The exact-match count therefore
   underreports lexical availability and exposes a real inflection/translation
   shape gap.
2. **FreeDict is useful for direct simple correspondences** but not a complete
   corpus source. Its exact-gloss count must be read separately from lemma
   presence.
3. **PoC 02 is the strongest form inventory** for inflected Spanish (21/21
   inflection forms), but it is not a Russian source and must remain research-only.
4. **Expressions are a blocker:** only 4/15 have any exact candidate; most need
   an expression index or `Missing/Unresolved`. Do not fabricate a literal
   translation.
5. **Regional senses are weak:** 4/16 exact expected glosses. `guagua`/`bus`,
   `chamba`, `palta`, etc. need explicit regional source data or `Missing`.
6. **The priority set is the hard part:** 16/33 expected glosses exact. This is
   a source/mapping gap, not an invitation to relax correctness.

## Consequences for checkpoint B

- Resolve `form → lemma/POS` from the Spanish form layer (PoC 02/Kaikki), then
  `lemma/POS → Russian meaning` from FreeDict/Kaikki.
- A one-to-one exact gloss check is not sufficient. The next B step is a reviewed
  mapping table for the corpus, including inflection/tense shape and expressions.
- If a form has no Russian meaning, show `Missing/Unresolved`; never use the
  English gloss.
- The corpus can be updated only by a recorded version before results; do not
  edit expectations to fit the probe.
- No source data is committed; PoC 02 is untouched.

## Reproduction

```sh
python3 experiments/06-integration/INT1/research/coverage_probe.py \
  --corpus experiments/06-integration/INT1/corpus.tsv \
  --freedict /path/to/spa-rus.tei \
  --kaikki /path/to/ru-es.jsonl \
  --poc02-db /path/to/spanish.db \
  --out /tmp/int1-coverage.tsv
```

The paths are inputs; no source data is bundled into the repository.
