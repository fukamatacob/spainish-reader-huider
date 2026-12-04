# R1 evidence — RECOVERY-INDEPENDENT-DEV-01 Stage C / R1

Text-free logs only. No corpus, MT strings, private evidence or paired records
are stored here.

Environment: `3.11.14 1.26.4 1.5.2` (Python / numpy / scikit-learn), pinned
`aligner-compact-01/.venv-onnx`.

| Log | Command | Result |
|---|---|---|
| `adapter-tests.txt` | `python -B -m unittest discover -s experiments/06-integration/LEXICAL-EVAL/semdev-unowned-target-recovery-01 -p 'test_*.py' -v` | exit 0, 46 tests OK |
| `run-semdev-tests.txt` | `python -B -m unittest discover -s experiments/06-integration/LEXICAL-EVAL/recovery-independent-dev-01 -p 'test_run_semdev.py' -v` | exit 0, 17 tests OK |
| `replay-tests.txt` | `python -B -m unittest discover -s experiments/06-integration/LEXICAL-EVAL/recovery-independent-dev-01 -p 'test_replay_candidate.py' -v` | exit 0, 35 tests OK |

The combined discovery over `recovery-independent-dev-01` (both test modules)
runs 52 tests, exit 0.

## Zero-inference parity check (development, not part of the suite)

The new replay pipeline was run in-process against the already frozen #104
120-case baseline vectors with module constants substituted in memory only
(120 cases / `SD01-` / `bb1750fb…`). It reproduced the frozen #121 aggregates
exactly:

```
rows 120
baseline OK 97 / ABSTAIN 23 / ERROR 0
candidate OK 100 / ABSTAIN 20
added_edges 270, recovered 270, rejected 17
changed_status 7, changed_primary 13
```

Per-case parity against `semdev-unowned-target-recovery-01/evidence/candidate-records.jsonl`
(edges, candidate pair digest, audit decisions, status, span offsets, primary
digest) was 120/120 with 0 differences.

No model was loaded, no Bergamot/ONNX session was created, and no SEMDEV-02
prediction exists.
