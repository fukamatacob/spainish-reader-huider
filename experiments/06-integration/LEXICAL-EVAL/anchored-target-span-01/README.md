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

### Upstream failure rows (R1 correction)

The accepted R2 baseline can contain explicit `ERROR` records. Their entry
contract is `case_id`, `row`, `upstream_failure`, `tensor_file` and
`baseline_word_pairs: None`, plus `onnx_session_run_calls` and
`partial_tensor_evidence` when the runner persisted diagnostics. Such an entry
has **no** `baseline_extraction`, **no** `baseline_pairs` and may have **no**
selected source indices or tensors.

`run_case` therefore checks `upstream_failure` before reading any success-only
field. Failed rows are preserved through the accepted R2 `_failure_evidence`,
which keeps the original `ERROR` extraction, its reason and detail, the
available partial tensor inventory and the `tensor_file` name in both
configurations. Recovery is never dispatched for a failure, every failed input
stays in the paired output, and a non-OK status without the failure flag fails
closed instead of guessing. `selected_source_indices` is empty when the failure
record does not carry one.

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
- Upstream failures in this frozen set: **0**. The failure path is exercised by
  a separate full replay over a real runner-produced baseline (see Tests).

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
$PY -B -m unittest test_failure_rows -v
```

`test_anchored_span` covers: no proposed edges; adjacent extension on either
side; multiple consecutive proposed lexical tokens; disconnected component;
missing intermediate lexical token; punctuation between supported lexical tokens;
proposals from unselected source words; original-edge preservation; unchanged
baseline ABSTAIN; exact UTF-16 target extraction including a surrogate pair; zero
new technical abstentions; the OK-to-non-OK invariant blocker; the replay output
contract; and the real R2 failure entry contract — a failure with no
`baseline_extraction`, one with a `detail`, one with partial diagnostics, one
without tensors, one without a selection, and no Recovery dispatch.

`test_failure_rows` runs the **complete 240-row paired replay** over a baseline
produced by the real runner (`run_semdev.run_batch`) through the existing
accepted R2 fixture builder: seven genuine `ALIGNMENT_OR_EXTRACTION_ERROR` rows,
six carrying malformed partial diagnostic NPZ archives (mismatched batch shapes,
float `token_type_ids`) and one overlength case with no arrays. It reuses
`test_runner_error_integration` unchanged, so the failure evidence is
runner-generated rather than hand-enriched.

## Parity

The R1 correction leaves the frozen SEMDEV-02 technical evidence byte-identical:

```
paired-records.jsonl  SHA-256 0f1e88ffd3a12fcfafeb006ae2b9cdff9d56fd403b69126fbd612989fdc2a1f2
```

All 240 decisions, admitted edges, extraction objects, statuses and primary
translations reproduce exactly; the only summary changes are additive counters
for the (zero) upstream failures. No semantic re-evaluation was performed.

## Replay

```
$PY -B anchored_span.py \
  --records <stage-d-run1>/records.jsonl \
  --tensors <stage-d-run1>/tensors \
  --output <worktree>/artifacts/ANCHORED-TARGET-SPAN-01/replay1
```

The output must be a new direct child of the ignored private root. Zero
inference: saved vectors only.

## Source-only handoff bundle

The independent-execution bundle contains **only the files added by this
experiment** — `anchored_span.py`, `test_anchored_span.py`, `test_failure_rows.py`,
this README and `evidence/summary.json`. It deliberately does not duplicate the
already verified accepted R2 source archive
(`RECOVERY-INDEPENDENT-DEV-01-R2-SOURCE.zip`, SHA-256
`85fbab3c6830a971cf988dea0e46456283c6c50611b4e533891f5d640bee0291`), which
supplies `replay_candidate.py`, `adapter.py`, `simalign_core.py`, the upstream
SimAlign package and the retained test modules.

Layout: extract the bundle, then overlay its
`anchored-target-span-01/experiments/...` tree onto the extracted R2 base that
already contains `recovery-independent-dev-01/`. The accepted module paths are
resolved relative to the experiment directory, so the overlay keeps
`anchored_span.py` pointing at the accepted replay and adapter.

```
# after extracting both archives side by side
cp -R ANCHORED-TARGET-SPAN-01-SOURCE/anchored-target-span-01/experiments \
      <r2-base>/recovery-independent-dev-01/
cd <r2-base>/recovery-independent-dev-01/experiments/06-integration/LEXICAL-EVAL/anchored-target-span-01
$PY -B -m unittest test_anchored_span -v     # expected: 31 tests OK
$PY -B -m unittest test_failure_rows -v      # expected: 11 tests OK
```

The bundle is not committed; it is produced at
`artifacts/ANCHORED-TARGET-SPAN-01/ANCHORED-TARGET-SPAN-01-SOURCE.zip`. It
contains no models, datasets, paired evidence, predictions, credentials or gold.
`SOURCE-IDENTITIES.txt` and `.json` list SHA-256 and byte size for every file,
and `COMPATIBILITY.txt` records the expected runtime.

The 240-case replay itself additionally needs the sealed private Stage D
evidence (`RECOVERY-INDEPENDENT-DEV-01-STAGE-D-EVIDENCE.zip`, SHA-256
`59e77036abf9d9afa0981599d0f4d1ae470b22fe41dc04fbcc7a9c2b5812e401`). That
archive is not part of the source bundle; it stays in private storage.
