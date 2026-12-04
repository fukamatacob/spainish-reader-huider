# R1/R2 evidence — RECOVERY-INDEPENDENT-DEV-01 Stage C

Text-free logs only. No corpus, MT strings, private evidence or paired records
are stored here.

Environment: `3.11.14 1.26.4 1.5.2` (Python / numpy / scikit-learn), pinned
`aligner-compact-01/.venv-onnx`.

| Log | Command | Result |
|---|---|---|
| `adapter-tests.txt` | `python -B -m unittest discover -s experiments/06-integration/LEXICAL-EVAL/semdev-unowned-target-recovery-01 -p 'test_*.py' -v` | exit 0, 46 tests OK |
| `run-semdev-tests.txt` | `python -B -m unittest discover -s experiments/06-integration/LEXICAL-EVAL/recovery-independent-dev-01 -p 'test_run_semdev.py' -v` | exit 0, 17 tests OK |
| `replay-tests.txt` | `python -B -m unittest discover -s experiments/06-integration/LEXICAL-EVAL/recovery-independent-dev-01 -p 'test_replay_candidate.py' -v` | exit 0, 35 tests OK |
| `runner-error-integration-tests.txt` | `python -B -m unittest discover -s experiments/06-integration/LEXICAL-EVAL/recovery-independent-dev-01 -p 'test_runner_error_integration.py' -v` | exit 0, 11 tests OK |
| `combined-tests.txt` | `python -B -m unittest discover -s experiments/06-integration/LEXICAL-EVAL/recovery-independent-dev-01 -p 'test_*.py' -v` | exit 0, 63 tests OK |

## R2 regression

`test_runner_error_integration.py` drives the real `run_semdev.run_batch` with
its existing synthetic doubles over 240 cases. Seven cases carry the runner's own
pre-validation feed defects (`mask`, `shape`, `dtype`, `count`, `input_ids`,
`token_types`, `overlength`); the remaining 233 succeed. The runner persists the
malformed feed arrays before validating them, so six ERROR rows carry diagnostic
NPZ archives with a truncated row or a float `token_type_ids`, and one persists
no tensors.

The sealed run is then passed through the complete `replay_candidate.replay`.
Asserted:

- the runner genuinely produced those malformed diagnostics (truncated
  `feed_input_ids` shape `[1, n]`, float32 `feed_token_type_ids`, one row with no
  NPZ);
- all 240 input IDs remain accounted for in order, 233 success + 7 upstream
  failures;
- each ERROR row stays ERROR in both configurations with
  `ALIGNMENT_OR_EXTRACTION_ERROR` preserved, empty `added_edges` /
  `recovery_audit` and no status or primary change;
- Recovery is dispatched exactly 233 times (once per successful row) and never
  for a marker row;
- unexpected diagnostic array names are accepted for ERROR rows and reported in
  `partial_tensor_evidence`;
- a corrupted diagnostic NPZ, a re-saved archive whose recorded shape no longer
  matches, and an unreadable archive all block replay before any Recovery call;
- successful rows still enforce the exact `A.ALL_ARRAYS` inventory and the full
  `A.validate_record` contract.

Before the fix the runner-produced shape defect was rejected with
`feed_input_ids must be a two-row batch`, and a legitimate unexpected feed name
was rejected with `unexpected stored arrays ['feed_unexpected_ids']`. Both now
replay as preserved failures.

## Zero-inference parity check (development, not part of the suite)

The replay pipeline was re-run against the already frozen #104 120-case baseline
vectors with module constants substituted in memory only. Per-case parity with
`semdev-unowned-target-recovery-01/evidence/candidate-records.jsonl` (edges,
candidate pair digest, audit decisions, status, span offsets, primary digest) is
**120/120 identical**, matching the frozen #121 aggregates.

No model was loaded, no Bergamot/ONNX session was created, and no SEMDEV-02
prediction exists.
