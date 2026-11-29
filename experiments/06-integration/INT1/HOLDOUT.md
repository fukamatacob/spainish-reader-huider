# INT1 — independent holdout

> **Language-direction note (SPEC v0.22):** the Russian-primary experiment is
> withdrawn from INT1. The product requirement is Spanish → English. This file
> is preserved as historical INT1 work until the English B2 plan replaces it.

**Status:** agent-draft holdout, not used to tune the ranker. Human review is
pending. Do not add these items to the ranker rules or adjust them after seeing
the B/C/D results.

The machine-readable set is [holdout.tsv](holdout.tsv): **30** contexts distinct
from [corpus.tsv](corpus.tsv). It covers the same risk areas (ambiguous forms,
inflection, expressions, regional lexis, negation) but is not used by
`SimpleContextRanker` or the fixed corpus harness.

## Purpose

- Detect overfitting to the 100-item development corpus.
- Report candidate recall, auto-selection, Wrong, Ambiguous, Missing and Russian
  quality separately on data not used for tuning.
- Keep the holdout provisional until a bilingual reviewer checks it.

## Rules

- The ranker and source mapping are not tuned on this file.
- If a holdout item reveals a bug, it may be investigated, but the item is not
  silently copied into the development corpus.
- Results are reported separately from the development corpus.
- `used_for_ranking=no` for every row.
