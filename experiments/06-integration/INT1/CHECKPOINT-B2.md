# INT1 — checkpoint B2 status

> **Language-direction note (SPEC v0.22):** the Russian-primary experiment is
> withdrawn from INT1. The product requirement is Spanish → English. This file
> is preserved as historical INT1 work until the English B2 plan replaces it.

**Status:** **B2 provisional complete for the integration prototype.** The pack
is not accepted as a full Spanish–Russian dictionary. B2 → C is allowed with the
provisional artifact; source search and human review continue.

## Approved constraints implemented

- Russian primary; English optional.
- Contextual Russian form is primary only when source-backed/reliable; otherwise
  the dictionary lemma meaning is shown and grammar is separate.
- No generated inflected forms without confirmation.
- Minimal longest-match expression index; no general MWE/NLP runtime.
- Regional meanings only from confirmed sources; otherwise `Missing/Ambiguous`.
- No English gloss as Russian evidence.
- Independent 30-item holdout, not used for ranking.
- Provisional pack data remains outside Git and is not distributable.

## Core additions

- `contextualRussian` and `grammarLabel` in `LexicalMeaning`.
- `ExpressionIndex` / `LongestMatchExpressionIndex` with surface variants.
- `DelimitedLanguagePack` prototype reader for the provisional pack.
- 14 Language Core tests now (27 core JVM tests total), including expression
  match/fallback and pack parsing.

## Provisional pack

See [PROVISIONAL-PACK.md](PROVISIONAL-PACK.md). Key result:

- 550 meaning rows / 70 forms;
- development non-expression: 79/85 any Russian, 68/85 expected lemma/POS,
  43/85 exact expected Russian;
- priority: 25/30 lemma/POS, 15/30 exact expected Russian;
- holdout: 22/23 any Russian, 19/23 lemma/POS, 9/23 exact;
- 22 expression forms still have no meaning.

The exact expected-Russian rate is below half of the full development corpus, so
the agreed source-review gate is active. The pack is **integration-only**, not a
user-facing quality claim.

## What is not done

- No final/source-approved Russian mapping; no legal review.
- No expression data in the pack.
- No regional source data for the weak cases.
- No app/Reader/Word Card integration yet; C is next.
- No User DB migration yet; contract/upgrade test must precede it.
- No physical build.
- Human review of the 33 priority cases and the 30 holdout items is pending.

## Next

C:
- integrate the provisional pack into the Reader/Card;
- implement contextual-vs-dictionary display and minimal highlight;
- fix popover/Word Card closing and offline DeepSeek messages;
- add Compose tests and an internal debug build;
- then D with separate metrics (candidate recall, auto-selection, Wrong,
  Ambiguous, Missing, Russian quality) on corpus + holdout.
