# INT1 — checkpoint C (English) status

**Status (historical C checkpoint):** **C acceptance targets were met on the
real PoC 02 English pack for meaning-correct automatic resolution at this
checkpoint.** No D/physical build is claimed.

> **POST-AUDIT-01 note.** The 87/13 result below is the historical C checkpoint.
> A later 0.3.0 run recorded 88/12 in [FIX-RESULT.md](FIX-RESULT.md) and
> `results/`; this file is not silently rewritten. The “C target” column was
> **not independently pre-registered** — it is a post-hoc project target, not a
> preregistration. Do not cite 100% precision on this corpus as a general
> quality claim.

**Branch:** `task/int1-language-core`
**Pack:** real-data subset derived from PoC 02 variant A, read-only; 80,244
meaning rows, 19,774 selected forms, 9,023 real expression rows. Data remains
external/ignored; no distribution.

## 1. Acceptance result

Authoritative run: [results/english-pack-audit.txt](results/english-pack-audit.txt)
and [results/core-tests/TEST-…EnglishPackAuditTest.xml](results/core-tests/TEST-net.awkay.spanishreader.integration.core.language.EnglishPackAuditTest.xml).

| Metric | Result | C target |
|---|---:|---|
| Candidate meaning recall | **93/100** (strict source-form 88/100) | ≥79 PASS |
| Resolved | **87/100** | — |
| Correct Resolved (English meaning) | **87/100** | ≥50 PASS |
| Wrong Resolved (English meaning) | **0/100** | ≤5 PASS |
| Precision among Resolved | **100%** | ≥90% PASS |
| Ambiguous | 13 | measured separately |
| Missing | 0 | measured separately |
| Expression-resolved | 15 | — |
| Exact lemma + POS + meaning | 82/87 (94.3%) | — |
| Form-label mismatches | 5 | — |

Independent unseen holdout `holdout-en-2.tsv` (run once after the rules were
frozen): **29/30 candidate recall (strict 28/30), 27 correct, 0 wrong, 3 ambiguous, 1
form-label mismatch**, precision 100%. See
[HOLDOUT-2-C.md](HOLDOUT-2-C.md). This is a generalisation check, not a second
tuning set.

**Important:** the pack is corpus-targeted. Dev/holdout target words were
explicitly included in the selected-form set, so these candidate-recall and
Resolved numbers are closed-set results and potentially inflated. They are not
ordinary-text accuracy. See [PACK-SELECTION.md](PACK-SELECTION.md).

The five form-label mismatches are `no`×2 (corpus `PART`, source `ADV`), `sí`×2
(corpus `ADV`, source `X`) and `muy` (corpus lemma `muy`, source lemma `mucho`).
Their English meanings are correct. They are reported separately rather than
silently counted as exact source-form agreement.

Ambiguous items are deliberate conservative results, not crashes or missing
forms: regional polysemy (`plata`, `chamba`, `carro`, `colectivo`, `foco`,
`pileta`, `papa`), `jugo` (juice/substance), `palta`, `chévere`, `linda`,
`falta` (the real `hace falta` surface is absent; only `hacer falta` records
exist), and `banco` (the corpus expects an ambiguous result).

## 2. What changed in C

- Real multiword forms plus the real `expressions` table are exported: **9,023
  expression rows**. Proper-noun expressions are excluded. The index is
  head-based, so an expression replaces a word only when the tapped token is a
  content head. `cómo estás` no longer replaces `cómo`; `echo de menos` resolves
  when `echo` is tapped. A trailing `de` also accepts the real contraction
  `del` (`a pesar del frío`).
- Real `sense_index`, `lexeme_uid` and the source frequency analysis are carried
  into the pack. The ranker uses them as priors, not as invented meanings.
- Accent-folded lookup accepts both source spellings (`cómo`/`como`,
  `está`/`esta`) without changing the reader token.
- A determiner/possessive context prefers a noun reading (`mi celular`), while
  competing noun senses remain Ambiguous.
- Added explainable rules for `ya`, `por`, `muy`, `hay`, `nada`, `nadie`, `ni`,
  `mientras`, `mucho`, plural `ventana(s)`, `bajo` and the existing cases.
- Minimal learning highlight, popover dismissal and offline DeepSeek fixes
  remain in the same card path.

## 3. Tests

- Post-fix 0.3.0 core JVM: **44/44 PASS** with the real pack and owner ordinary
  TXT (including real-pack, natural-set and diagnostic tests). See
  [TEST-COUNT-AUDIT.md](TEST-COUNT-AUDIT.md).
- App JVM: **16/16 PASS**.
- App instrumentation: **22/22 PASS** (adds the real-pack Reader/Card and offline
  preflight tests).
- Real-pack audit: **1/1 PASS** when `INT1_EN_PACK`, `INT1_CORPUS_EN` and
  `INT1_EN_EXPRESSIONS` are supplied; skipped in a clean checkout without the
  unresolved-licence data.
- Emulator smoke (S25 AVD): card `ventana · NOUN: window`; dismissal leaves the
  pale amber learning highlight. Screenshots:
  [card](results/screenshots/06-english-card-final.png),
  [highlight](results/screenshots/07-english-highlight-final.png).

## 4. Remaining limits / not claimed

- The English pack is an internal C subset, not a distributable Language Pack.
  PoC 02 licences/provenance remain unresolved.
- Regional senses are ranked by real tags only for clear cases (`guagua`); a
  general reader-region policy is not implemented. Regional polysemy therefore
  stays Ambiguous instead of guessing.
- `hace falta` has no exact real surface form in the selected data; it remains
  Ambiguous.
- The strict source-form (lemma/POS) result is 82/87, not 87/87; the five
  mismatches above are taxonomy/annotation differences, not wrong English.
- Corpus and holdout English labels remain agent drafts
  (`agent_draft_needs_english_review`); they are not independent linguistic
  validation. The audit is reproducible, but acceptance still needs
  owner/reviewer judgment.
- The old `holdout-en.tsv` was used to find two general expression-index bugs and
  is now a diagnostic set; `holdout-en-2.tsv` is the final unseen run.
- No physical S25 Plus installation: only the emulator is connected.
- No D packaging/ordinary-text coverage claim, no push/merge, no live API.

## 5. Post-C physical finding (S25 Plus)

The owner's physical Reader produced `vino · NOUN: wine` for
`Mateo vino después de desayunar.`; the `venir / came` answer appeared only after
Clarify with AI. Local reproduction confirms the pack has 18 `venir/VERB`
candidates, but the local ranker selects `vino/NOUN: wine` because the source
frequency row is noun and the narrow `vino` context rule does not match
`vino después`. This is a real local main-value error, not a DeepSeek result.
See [VINO-DIAGNOSIS.md](VINO-DIAGNOSIS.md).

The physical Reader also exposed equal-weight alternative overload for
`familia`, `música`, `mujer`, `parque` and `juntos`, and an offline DeepSeek
observation. The C corpus metrics therefore are **not** user-quality evidence.

**Post-C fix:** 0.3.0 implements the general contextual selector, main+More card
flow, `música` contamination fix, context-aware cache and pre-loading offline
preflight. Required and fresh regression results are in
[FIX-RESULT.md](FIX-RESULT.md). The APK is `5c1c65fc…9161b` (versionCode 3).

## 6. Next step

Checkpoint C, then take an explicit D decision. D still needs:

1. ordinary-text coverage measurement on text that is not the tuning corpus;
2. a packaging/licence decision for the real PoC 02 derivative;
3. one physical S25 Plus installation with the real pack;
4. a new unseen holdout, not used for the rules above, for independent
   evaluation.

Do not present the emulator run as a physical-device validation.
