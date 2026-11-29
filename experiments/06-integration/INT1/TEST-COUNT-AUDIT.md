# INT1 — test-count audit (B → C)

> **POST-AUDIT-01 note.** This document is historical for 0.3.0. Its 44/44 core
> and 22/22 instrumentation figures are not current. The actual 0.3.1 run is
> **95 JVM + 54 Android = 149/149**: see
> [TEST-EVIDENCE-0.3.1.md](TEST-EVIDENCE-0.3.1.md). Do not use the old totals as
> the current gate.

**Question:** did core JVM tests drop from 24 (B) to 20 (C)?

**Answer:** no test coverage was lost. The "20" in the C report was the
`LocalLanguageCoreTest` class only, not the core JVM total. The tracked B
checkpoint reported **27** core JVM tests, not 24. After the 0.3.0 contextual
fix the core JVM total is **44/44** with the real pack and owner text (including
the new real-pack, natural-set and diagnostic tests). See the post-fix section.

A likely source of the “24” is a different integration: the 05B review records
**Android instrumentation 24/24** (and JVM 20/20) under
`reviews/ReaderHuider-review-05ab-r2` and `worktrees/reviews/review-05ab-r2`.
That is not INT1 core JVM. The tracked INT1 B checkpoint says 27 core JVM.

## Evidence

### B checkpoint (tracked)

[CHECKPOINT-B.md](CHECKPOINT-B.md), section “2. Tests”:

> PASS, **27 core JVM tests total** (8 existing document/tokenizer + 5 importer +
> **14 new Language Core**), 0 failures/errors/skips.

### Current C state

From `core/build/test-results/testDebugUnitTest/` and the source annotations:

| Class | Tests |
|---|---:|
| `ReaderCoreTest` | 8 |
| `TxtImporterTest` | 5 |
| `LocalLanguageCoreTest` | **20** |
| **Core JVM total without external data** | **33** |
| **Core JVM total with both external runs** | **35** |
| `EnglishPackAuditTest` (only when external real pack/corpus are supplied) | 1 |
| `OrdinaryTextAuditTest` (only when external pack + owner TXT are supplied) | 1 |
| `HomographDiagnosisTest` (diagnostic only; external pack) | 1 |
| `RealPackSelectionTest` (required regressions; external pack) | 5 |
| `NaturalSelectionEvaluationTest` (frozen post-fix set) | 1 |
| `FreshNaturalEvaluationTest` (fresh post-fix set) | 1 |
| `FinalUnseenEvaluationTest` (final evaluation set) | 1 |

`LocalLanguageCoreTest` grew 14 → 20. The extra tests cover:
source sense order/frequency prior, determiner→noun, expression head behavior,
verbal expression first head, regional homonym ambiguity and accent-folded pack
lookup.

`ReaderCoreTest` and `TxtImporterTest` counts are unchanged (8 and 5).

### Why five test names disappeared

`git diff 5747815..HEAD` shows five Russian-specific tests were **replaced by
language-neutral/English equivalents**, not deleted:

| B test | C equivalent |
|---|---|
| `languageCoreRussianResultReachesTheReaderCardPath` | `languageCoreEnglishResultReachesTheReaderCardPath` |
| `singleRussianCandidateResolvesWithoutADictionaryLottery` | `singleTranslationCandidateResolvesWithoutADictionaryLottery` |
| `englishOnlyNeverBecomesARussianResolution` | `missingTranslationNeverBecomesResolved` |
| `expressionWithoutRussianIsMissingNotEnglish` | `expressionWithoutTranslationIsMissing` |
| `delimitedPackParsesContextAndProvenanceWithoutEnglishFallback` | `delimitedPackParsesContextAndProvenance` |

The same invariants remain: a single source meaning resolves, no-translation is
`Missing` rather than invented, provenance is parsed, and the card path still
receives a LanguageCore result.

### App tests

- app JVM: **16/16** (`LlmErrorPresenterTest` 5, `OfflinePolicyTest` 5,
  `ReaderModelsTest` 3, `ReaderSupportTest` 3).
- instrumentation: **19/19** (adds the English card path and highlight
  occurrence). This is higher than the B checkpoint’s 18/18; no loss.

## Correction

The C report should have said:

> core JVM: 33/33 active tests without external data (8 + 5 + 20); 34/34 when the
> real-data audit is supplied; 35/35 when the owner ordinary TXT is also supplied;
> 44/44 including the 0.3.0 real-pack/regression/diagnostic tests.
>
> App instrumentation after 0.3.0: **22/22** (19 existing + 3 real-pack path
> tests).

It said “20/20”, which was only `LocalLanguageCoreTest`. That reporting-scope
mistake is corrected in [CHECKPOINT-C-EN.md](CHECKPOINT-C-EN.md).

No test file was removed. The only repeatable scope difference is the real-data
audit, which is skipped without `INT1_EN_PACK`, `INT1_CORPUS_EN` and
`INT1_EN_EXPRESSIONS`.
