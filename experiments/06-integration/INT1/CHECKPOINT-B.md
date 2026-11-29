# INT1 — checkpoint B status

> **Language-direction note (SPEC v0.22):** the Russian-primary experiment is
> withdrawn from INT1. The product requirement is Spanish → English. This file
> is preserved as historical INT1 work until the English B2 plan replaces it.

**Status:** **PARTIAL — core foundation only.** Checkpoint B is not a working
Spanish–Russian dictionary yet. The next step is the reviewed source/mapping
pack, not UI integration.

**Date:** 2026-11-28
**Branch:** `task/int1-language-core`
**Base:** `dcf9ec88721fea04ba04fae9eff7463e74e1fe5b`

## 1. Implemented in this checkpoint

New pure Kotlin domain code in `:core`:

- `WordTarget`, `LexicalMeaning`, `WordAnalysis`, `LanguagePack`,
  `ContextRanker`, `LanguageCore` (`LanguageModels.kt`);
- `SimpleContextRanker` — limited, explainable rules for `vino`, `banco`,
  `como`, `bajo`, `llama`, `fui`, `guagua`, `no`, `tranquilo`, `abuela`, `quejas`;
- `LocalLanguageCore` — form candidates → Russian-only filter → ranker →
  `Resolved | Ambiguous | Missing | Error`;
- English-only candidates cannot become a Russian resolution;
- no network dependency, no LLM, no User DB change;
- minimal longest-match expression index with surface variants; expression
  without Russian is `Missing`, not an English fallback.

A 30-item [holdout](HOLDOUT.md) is created and explicitly not used for ranker
tuning.

The rule engine is intentionally not a general WSD model. Ambiguous cases stay
`Ambiguous`; it does not invent a translation.

## 2. Tests

Command:

```sh
./gradlew --offline --no-daemon --rerun-tasks :core:testDebugUnitTest
```

Result: **PASS**, 27 core JVM tests total (8 existing document/tokenizer +
5 importer + **14 new Language Core**), 0 failures/errors/skips.

Covered:

- `vino` verb/noun contexts;
- `abuela` not `abuelo`;
- negation `no` and `tranquila` adjective;
- `banco` bench/bank and ambiguous without context;
- `guagua` regional bus; English-only/`baby` cannot become a Russian result;
- single Russian candidate;
- English-only `Missing`;
- `como` interrogative/verb, `bajo` preposition/adverb, `llama` noun/verb,
  `fui` ir/ser;
- longest expression match (`di cuenta de`) and expression without Russian → Missing;
- holdout exists separately and is not used by the ranker.

Test XML is copied under `results/core-tests/`.

## 3. Source coverage probe

[COVERAGE-PROBE.md](COVERAGE-PROBE.md) and
[research/coverage_probe.py](research/coverage_probe.py) are preliminary.

Key results for the fixed 100-item corpus:

| Signal | Count |
|---|---:|
| FreeDict lemma present | 64 |
| FreeDict expected gloss exact | 29 |
| Kaikki lemma present | 77 |
| Kaikki expected gloss exact | 47 |
| PoC 02 form maps to expected lemma | 84 |
| PoC 02 form maps to expected lemma/POS | 80 |
| FreeDict or Kaikki expected gloss | 49 |
| Priority cases with expected gloss | 16 / 33 |

An earlier draft reported FreeDict 13 and PoC 67 because the probe compared
`NOUN`/`VERB` with FreeDict `n`/`v` and did not use POS-family normalization.
After correcting the probe, the values are 64 and 80. The A2 99.12% is a
different token-level “gold lemma anywhere” metric; see
[COVERAGE-PROBE.md](COVERAGE-PROBE.md).

These are **not** quality or WSD results. They expose:

- Kaikki has strong Spanish lemma coverage (77/100; 21/21 inflection lemmas),
  but glosses are usually lemma meanings, not inflected contextual Russian;
- FreeDict is useful for simple direct correspondences, not full coverage;
- PoC 02 is the strongest form inventory but is not a Russian source and remains
  research-only;
- only 4/15 expressions have an expected exact gloss; an expression index is
  still required;
- regional senses are weak (`guagua`/`bus` etc.);
- exact expected-gloss matching undercounts synonyms and inflections, but the
  mapping/inflection gap is real.

## 4. What is explicitly not done

- No production Language Pack built or committed; source data remains external.
- No real FreeDict/Kaikki mapping table or manual sense alignment.
- No expression index.
- No inflection-aware Russian output (lemma gloss vs `пришёл`/`съел`).
- No Reader/Word Card integration; no app build for owner.
- No User DB migration; contract/upgrade test still pending.
- No learning highlight or offline DeepSeek changes in this checkpoint.
- No legal/distribution approval.

## 5. B exit criteria (not met yet)

1. Reviewed mapping from Spanish form/lemma/POS to Russian meanings for the
   priority corpus, with source/version/licence recorded.
2. Expression handling decision/index.
3. Regional `guagua`/similar sense data or explicit `Missing`.
4. A provisional Language Pack and corpus harness producing candidate recall,
   auto-selection, Russian quality and unresolved counts.
5. No English fallback, no invented translation, no confident wrong on critical
   cases.
6. Corpus review status updated (bilingual reviewer where available).

## 6. Next

- B2: build a reviewed mapping/prototype pack for the 33 priority cases; decide
  inflection display policy; add expression handling.
- Then C: Reader/Word Card/learning highlight/offline DeepSeek integration.
- One owner build only at D.
