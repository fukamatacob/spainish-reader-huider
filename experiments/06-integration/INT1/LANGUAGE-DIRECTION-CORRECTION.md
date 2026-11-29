# INT1 — language-direction correction and impact assessment

**Status:** **PAUSED pending the Spanish → English reset.** This document is the
current authority for INT1 direction. The Russian-primary experiment is
superseded and archived; it is not a product requirement.

**Date:** 2026-11-28
**Worktree:** `worktrees/int1-language-core`
**Branch:** `task/int1-language-core`
**Current HEAD:** see git log (this correction commit)
**SPEC:** v0.22 restores the original Spanish → English requirement; v0.21 is
retained in history with a correction entry.

## 1. Immediate status

- B2/C work is paused.
- No new Spanish–Russian source research, FreeDict/Kaikki sense mapping or
  Russian translations will be made.
- Existing Russian documents, code, corpus and provisional pack are kept for
  history/possible later reuse; nothing is deleted.
- Language-agnostic components remain untouched.
- PoC 02 variant A is still read-only and unchanged.
- No Codex, push/merge, paid live requests or ledger changes.

The current worktree contains a **Russian provisional pack wired into the app**
from the paused C2 slice. It is an internal experiment, not a product build and
not evidence for the English product. Do not use it as the next owner APK.

## 2. Impact assessment

### Russian-specific work to pause/archive

| Area | What exists | Disposition |
|---|---|---|
| SPEC | v0.21 Russian-primary lines | Reverted by v0.22; history retained |
| Corpus | 100 contexts with Russian expected values; 30-item holdout | Archive; rewrite expected labels in English before B2 restarts |
| Source research | FreeDict spa-rus, Kaikki/ru-wiktionary, Russian coverage/mapping | Archive; no further work |
| Provisional pack | 550-row Spanish→Russian pack (external, ignored asset) | Keep outside Git; not a product asset, not distributed |
| Language models | `russian`, `contextualRussian`, Russian-only filtering/messages | Russian-specific; adapt minimally to English after plan approval |
| Card/app | Russian pack loader, Russian missing text, Russian test | Internal C2 slice; disable/replace before English build |
| Tests | Russian strings in synthetic Language Core/controller tests | Keep as history; add English tests; do not count as English quality |

### Language-agnostic components to retain

- `LanguageCore`/`LanguagePack` boundaries and `WordAnalysis` states
  `Resolved | Ambiguous | Missing | Error`;
- form → lemma/POS/morphology pipeline and candidate retention;
- contextual ranking architecture (grammar/agreement/nearby words/expressions);
- alternatives and no-unconditional-top-1 policy;
- `WordTarget`, `ExpressionIndex`/longest-match idea;
- Word Card state machine and popover/Word Card closing fixes;
- LookupEvent display/visibility and planned learning highlight;
- offline DeepSeek classification, messages, retry and local-card continuity;
- `DelimitedLanguagePack` parsing shape (needs a translation-language/column
  adaptation, not a new architecture);
- read-only PoC 02 form/lemma inventory.

### Changes needed to return to Spanish → English

1. **Data:** use PoC 02 variant A read-only as the primary candidate for English
   glosses, forms and morphology. Do not bundle/copy the 2.16 GB DB into Git or
   a distributable package; no licence/provenance conclusion is implied.
2. **Field semantics:** replace the Russian-specific meaning field with a
   language-neutral translation field, or map English into the existing
   `english` field. This is a small product-driven change, not a broad
   abstraction refactor. The final naming is part of the B2 contract.
3. **Filtering/messages:** filter on English/translation presence; missing text
   becomes English-facing; no Russian filter.
4. **Corpus:** keep the 100 Spanish contexts where useful; replace expected
   Russian values with English values and allowed synonyms. Keep priority cases;
   agent drafts remain provisional.
5. **App:** disable the paused Russian provisional pack loader; use an English
   source/adapter or the existing English fixture for the prototype. Remove the
   Russian missing message from the English path.
6. **Pack/provenance:** build an English provisional pack only after the PoC 02
   audit; keep source/version/licence per row; no distribution.
7. **User DB:** current events store the display gloss; source/meaning provenance
   still needs its additive contract/upgrade test. Do not change schema before
   that contract is approved.

## 3. PoC 02 English audit required before B2 resumes

Do not search for another dictionary yet. Check the existing database:

- candidate and form→lemma/POS coverage for the 100 contexts;
- English gloss presence and readability (not merely “a string exists”);
- sense correctness in context for `vino`, `como`, `bajo`, `abuela`, `guagua`,
  `no`, and expressions;
- ambiguity handling: `vino` verb/noun, `banco` bank/bench, etc.;
- top-1 vs context ranking, with Wrong/Ambiguous/Missing separated;
- Android-relevant lookup performance and DB packaging constraints.

If the English layer covers less than half of real representative usages after
B2, stop and report; do not silently add a new source or mass-translate.

## 4. Revised B2 → C → D plan (Spanish → English)

### B2 — English baseline

1. Impact assessment (this document) and SPEC v0.22 correction. **Done.**
2. Audit PoC 02 English coverage/form/lemma/POS/gloss quality on the fixed
   contexts, including the named ambiguity cases. **Done.**
3. Convert the 100-item corpus and 30-item holdout expected values to English;
   keep category/priority structure; mark agent drafts. **Done.**
4. Use real PoC 02 data (not a synthetic pack) and evaluate candidate recall,
   top-1/contextual selection and gloss quality. **Audit done; contextual
   selector still to implement.**
5. Decision: candidate coverage is above the 50% investigation threshold, but
   top-1/contextual quality is insufficient for acceptance. C now has a real
   PoC 02 English adapter and card path; target Resolved/wrong/precision is not
   met. See [CHECKPOINT-C-EN.md](CHECKPOINT-C-EN.md). Do not start D until the
   target or an approved alternative is reached; do not add a new dictionary
   without justification.

### C — Reader/Card integration (acceptance targets met on meaning)

Current C status is in [CHECKPOINT-C-EN.md](CHECKPOINT-C-EN.md). The real PoC 02
English pack, real multiword expressions, card, popover/offline fixes and minimal
highlight are integrated. The selector resolves **87/100** with **87 correct, 0
wrong meanings** (precision 100%, 13 ambiguous); candidate meaning recall is
**93/100**. This meets the C targets. Strict source-form agreement is 82/87;
five results have the correct English meaning but a different lemma/POS label
(`no`×2, `sí`×2, `muy`), reported separately. Ambiguous regional polysemy is not
guessed. D still needs an explicit decision, ordinary-text coverage, licence
packaging and a physical S25 Plus run.



- English primary card, contextual vs dictionary meaning, alternatives, grammar
  separately; no uncalibrated confidence.
- Word Card closing and word replacement; Back/X/outside behavior.
- Minimal LookupEvent-linked learning highlight; no decay/Learned.
- Offline DeepSeek messages/retry; local card always works.
- Additive User DB meaning/source schema only after contract/upgrade test.
- Emulator/ARM64 measurements.

### D — one owner build

- Separate metrics: candidate recall, correct automatic sense selection, wrong
  selection, ambiguous/unresolved, missing English meaning, English gloss
  quality.
- Development corpus and independent holdout reported separately.
- S25 Plus full user scenario; no Alpha claim.
- Synthetic-pack unit tests are not quality evidence.

## 5. B2 audit result — 2026-11-28

[ENGLISH-AUDIT.md](ENGLISH-AUDIT.md) records the real-data audit:

- development: form 100/100, lemma 84/100, lemma+POS 80/100, expected meaning
  82/100, top-1 lexical 54/100, top-1 contextual 39/100, wrong selection 27/100,
  ambiguous 98/100, missing expected meaning 18/100;
- holdout: expected meaning 22/30, top-1 lexical 11/30, wrong 11/30, missing 8/30;
- priority: top-1 lexical 15/33, wrong 13/33, expected meaning present 29/33.

Candidate coverage is above 50%, so B2 does not stop on the threshold. The
quality is not accepted: top-1 is unsafe and glosses need curation. No new source
and no synthetic pack is used. C must demonstrate a real PoC 02-backed contextual
selector/card before D.

## 6. Constraints

- Russian values are not part of INT1.
- Do not continue Russian source research or Russian sense mapping.
- Do not delete the Russian archive; mark it historical.
- No new dictionary search until PoC 02 English audit is complete.
- No Codex, push/merge or paid live requests.
- PoC 02 variant A unchanged; ledger unchanged.
