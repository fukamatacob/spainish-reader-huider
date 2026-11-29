# INT1 — unseen holdout 2 (English C)

**Status:** one independent evaluation after the C rules were frozen. Do not tune
on this file. The audit was rerun once only to record a strict candidate-recall
counter; no ranker, pack or expression-rule change was made after the first run.

**Set:** [holdout-en-2.tsv](holdout-en-2.tsv) — 30 new Spanish sentences with
agent-draft English labels. It was created after the C rules and the real pack
were in place. The old `holdout-en.tsv` had already been inspected while fixing
two general expression-index bugs (proper-noun expressions and `de` + `el` →
`del`), so it is no longer the final unseen set.

## Result

Source: [results/holdout2-audit.txt](results/holdout2-audit.txt) and
[result XML](results/holdout2/TEST-net.awkay.spanishreader.integration.core.language.EnglishPackAuditTest.xml).

| Metric | Result |
|---|---:|
| Items | 30 |
| Candidate meaning recall | **29/30** (strict source-form 28/30) |
| Resolved | **27/30** |
| Correct Resolved (English meaning) | **27/30** |
| Wrong Resolved | **0/30** |
| Precision among Resolved | **100%** |
| Ambiguous | 3/30 |
| Missing | 0 |
| Exact lemma + POS + meaning | 26/27 |
| Form-label mismatch | 1 (`muy` → source lemma `mucho`) |
| Expression-resolved | 12 |

## Remaining ambiguous items

- `H2-03` `banco` in “Nos sentamos en un banco del jardín.” — the narrow bench
  rule requires `parque`/`senté`/`madera`; `jardín` is not covered.
- `H2-04` `banco` in “Trabajo en un banco del centro.” — the bank rule requires
  money/office cues; “trabajo en un banco” is not covered.
- `H2-05` `llama` in “La llama de la vela se apagó.” — the flame rule requires
  `fuego`/`llama del`/`alta`/`baja`; `vela`/`apagó` is not covered.

These are conservative Ambiguous results, not wrong card meanings. They show the
remaining generalisation limit of the small context-rule set. The rule was **not**
extended after seeing them.

## Old holdout (diagnostic only)

`holdout-en.tsv` was used to discover and fix two general expression-index bugs:

1. proper-noun multiword expressions such as “Los Gatos”/“Las Flores” were being
   preferred over ordinary lowercase words;
2. a trailing `de` in an expression did not accept the real Spanish contraction
   `del` (“a pesar del frío”).

After those fixes it measured 21/30 correct, 0 wrong, 9 ambiguous, 1 form
mismatch, candidate recall 29/30. Because it informed those fixes, it is reported
as a diagnostic set, not as the final unseen holdout.

Labels in both holdouts are agent drafts and need owner/linguistic review. No
live API, no new dictionary, no tuned test answers.
