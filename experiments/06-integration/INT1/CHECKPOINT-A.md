# INT1 — Checkpoint A closure

> **Language-direction note (SPEC v0.22):** the Russian-primary experiment is
> withdrawn from INT1. The product requirement is Spanish → English. This file
> is preserved as historical INT1 work until the English B2 plan replaces it.

**Status:** **CLOSED for checkpoint A** on 2026-11-28. Checkpoint B may start
after this document is committed, provided the data/migration contracts below are
treated as the baseline.

**Worktree:** `worktrees/int1-language-core`
**Branch:** `task/int1-language-core`
**Base:** `dcf9ec88721fea04ba04fae9eff7463e74e1fe5b`
**No push/merge, no Codex, no paid/live requests, no PoC 02 DB change.**

## 1. Approved direction

- Russian is the primary translation language; English is optional/additional.
- INT1 combines the two V3 defects with the first offline Language Core:
  - popover/Word Card closing (outside tap, Back, X, replacement, focus clear);
  - offline DeepSeek no-connection vs unreachable-server messages;
  - local lookup/lemmatization/context ranking;
  - Russian meanings and alternatives;
  - LookupEvent ↔ learning highlight.
- One next build for the owner; no separate V4.
- V3 remains **DEVICE TESTED — PARTIAL**; its two defects are open until INT1 is
  built and tested.

## 2. Amendments accepted

1. The owner is **not** required to label all 100 corpus items.
   - Initial corpus: 100 items, agent-draft labels.
   - Bilingual reviewer (not necessarily owner) checks 25–40 key cases before B
     where available; all 100 before D.
   - If no reviewer is available, continue the prototype but keep the corpus
     explicitly provisional.
2. No User DB migration before the data contract and backward-compatibility test
   are approved.
   - Migration must be additive, preserve old history/position, and pass an
     upgrade test on a populated v1 database.
   - Store the document/occurrence, chosen meaning, source and selection method;
     avoid duplicating the whole context unnecessarily.
3. WSD is limited and explainable: grammar, agreement, nearby words, common
   expressions, explicit regional clues. No trained WSD model, no local LLM.
4. Learning highlight is minimal: neutral mark of successful acquaintance; viewing
   is not `Learned`; no decay, no automatic `Learned` status.
5. FreeDict and Kaikki are candidates, not an automatic merge; PoC 02 is a
   research morphology layer, variant A unchanged.
6. Legal review and full corpus review are required before acceptance/
   distribution, but do not block the technical prototype.

## 3. Checkpoint A documents

- [ARCHITECTURE.md](ARCHITECTURE.md) — layers, Language Core API, Reader/User DB/
  highlight boundaries, B/C/D plan.
- [WORD-CARD.md](WORD-CARD.md) — card states, no-top-1/no-confidence policy,
  closure state machine, AI boundary, tests.
- [SOURCES.md](SOURCES.md) — FreeDict/Kaikki/PoC 02 candidates, licences,
  preliminary coverage, allowed internal experiment list, legal blockers.
- [CORPUS.md](CORPUS.md) — 100 fixed occurrences, 33 priority cases, review
  status, composition.
- [corpus.tsv](corpus.tsv) — machine-readable corpus.
- [ACCEPTANCE.md](ACCEPTANCE.md) — Correct/Acceptable/Wrong/Unresolved rubric,
  metrics, gates, device evidence.
- [HOLDOUT.md](HOLDOUT.md) / [holdout.tsv](holdout.tsv) — independent 30-item
  set, not used for ranker tuning.

## 4. Initial source decision

- **FreeDict `spa-rus` 2025.11.23**, 11,982 headwords, TEI header CC BY-SA 3.0;
  first candidate for direct simple Spanish→Russian correspondences.
- **Kaikki / Russian Wiktionary Spanish extraction** (dump 2026-11-01, ~18.4 MB,
  16,677 entries, 21,464 senses, 20,870 with Russian glosses; CC BY-SA 4.0 +
  GFDL) as an additional Russian meaning/grammar/alternative source.
- **PoC 02 variant A**, read-only, as a research morphology/form layer; not a
  distributable combined DB.
- No automatic merge by lemma alone; mapping requires review.
- English glosses are not evidence of Russian meaning.
- No distribution of the combined pack until legal review.

Preliminary coverage from the research note: **3,456 / 5,982 ≈ 57.8%** of top
unique PoC 02 frequency lemmas have a Kaikki Russian-Wiktionary headword. This is
not a translation-quality metric and does not count inflected forms.

## 5. Gates for starting checkpoint B

- [x] Architecture/card/source/corpus/acceptance documents exist.
- [x] 100-item corpus fixed with target, lemma/POS, expected Russian, category,
      outcome and 33 priority cases.
- [x] Sources for internal experiment listed with versions, licences and
      restrictions.
- [x] Russian-primary/English-optional decision recorded; SPEC traceable edit
      separate.
- [x] User DB migration explicitly deferred until its contract is approved.
- [x] Worktree/branch separated from INT0.

Checkpoint B starts with the Language Pack prototype and `LanguageCore`, not with
the final migration or distribution. If the corpus/source mapping reveals a
blocker, stop and report rather than inventing a translation.

## 6. Open blockers (not blockers to B)

- No independent bilingual review yet; corpus labels are provisional.
- Legal compatibility of FreeDict CC BY-SA 3.0 and Kaikki CC BY-SA 4.0/GFDL is
  unresolved; no distribution.
- No shared sense IDs; mapping FreeDict/Kaikki/PoC 02 meanings needs review.
- Lemmatization of unseen forms is not solved by a dictionary-only baseline; may
  remain `Unresolved` or need a later engine decision.
- WSD limits are accepted; `banco` without context must stay ambiguous.
- User DB schema/migration must be approved before implementation.
- Learning highlight is minimal; full decay/qualified encounters are deferred.
- Physical S25 measurements happen in D; emulator is not a device claim.
- R4 remains blocked; no review claim.

## 7. Next action

Commit checkpoint A, update SPEC as a separate traceable change, then start
checkpoint B in this worktree: Language Pack prototype + `LanguageCore` +
corpus harness. No owner build until B/C are complete.
