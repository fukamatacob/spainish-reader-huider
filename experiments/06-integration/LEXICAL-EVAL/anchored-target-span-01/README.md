# ANCHORED-TARGET-SPAN-01

Status: **READY FOR REVIEW** — one bounded development experiment, CPU replay
only. Semantic evaluation remains with the technical lead.

Branch: `research/anchored-target-span-01`.
Base: `7ccd4e33c6b6a71e13fa23991efc007123db7a5d`.
Accepted technical implementation: `0e15c9d5756ecf56baf4278b8a5726090ab5692d`.

This directory is the only source change. It reuses the accepted R2 replay,
adapter, similarity calculation and frozen extractor **without modifying them**.

## Hypothesis

Global Recovery was rejected at Stage E because it changed the target span in
ways that caused CORRECT regressions, and all new abstentions came from
`DISCONTIGUOUS_TARGET_ALIGNMENT`. A structurally constrained operation that may
only *extend* an existing valid span — never admitting a disconnected component
or filling an unsupported lexical gap — should extend spans without creating new
abstentions.

## Fixed algorithm

1. Reproduce the Mutual ArgMax + U-LONGEST baseline through the accepted R2
   `load_baseline` gate.
2. A baseline row that is not OK keeps its baseline outcome; proposals are not
   attempted. This candidate does not recover missing translations.
3. For a baseline OK row, obtain proposals from the immutable
   `adapter.recover_unowned_targets`.
4. Keep only proposals whose source endpoint is in the selected source indices.
5. Work in lexical-target order via `core.is_lexical`. Punctuation is not a
   lexical gap.
6. With `B` the baseline's retained lexical target tokens and `P` the eligible
   proposal targets, take the maximal consecutive lexical component of `B ∪ P`
   that contains `B`.
7. Admit only proposals whose target lies in that component.
8. Merge with the complete original pair set and run the unchanged extractor
   with the original selected source indices.

Enforced invariants: every original edge preserved, no owned-target
reassignment, no gap filling, no disconnected component, and no fallback. An OK
baseline that becomes non-OK raises `InvariantViolation` and stops the run.

## Results (technical only)

| | OK | ABSTAIN | ERROR |
|---|---:|---:|---:|
| Baseline | 208 | 32 | 0 |
| Candidate | 208 | 32 | 0 |

- Status transitions: `OK->OK` 208, `ABSTAIN->ABSTAIN` 32. Changed status 0.
- Changed primary **25**. New technical abstentions **0**.
- Candidate attempted 208 rows; 163 had proposals.
- Proposed edges 370; eligible 34; admitted **27**; rejected 336 unselected
  source and 7 outside the anchored component.
- Extension direction: 17 rows extended left, 8 extended right.

Text-free aggregates are in [`evidence/summary.json`](evidence/summary.json).
This is development screening on an already-examined set, not independent
validation, and the counts are not a semantic improvement claim.

## Reuse and isolation

`anchored_span.py` loads the accepted `replay_candidate.py` by explicit path
under a private module name, so the baseline validation, adapter load and
extractor are the accepted ones. Nothing in
`recovery-independent-dev-01/` or `semdev-unowned-target-recovery-01/` is
modified.

## Tests

```
PY=/Users/gregorymatasov/Open Code Projects/ReaderHuider/worktrees/aligner-compact-01/experiments/06-integration/LEXICAL-EVAL/aligner-compact-01/.venv-onnx/bin/python
cd experiments/06-integration/LEXICAL-EVAL/anchored-target-span-01
$PY -B -m unittest test_anchored_span -v
```

Covered: no proposed edges; adjacent extension on either side; multiple
consecutive proposed lexical tokens; disconnected component; missing
intermediate lexical token; punctuation between supported lexical tokens;
proposals from unselected source words; original-edge preservation; unchanged
baseline ABSTAIN and ERROR; exact UTF-16 target extraction including a surrogate
pair; zero new technical abstentions; the OK-to-non-OK invariant blocker; and
the replay output contract.

## Replay

```
$PY -B anchored_span.py \
  --records <stage-d-run1>/records.jsonl \
  --tensors <stage-d-run1>/tensors \
  --output <worktree>/artifacts/ANCHORED-TARGET-SPAN-01/replay1
```

The output must be a new direct child of the ignored private root. Zero
inference: saved vectors only.
