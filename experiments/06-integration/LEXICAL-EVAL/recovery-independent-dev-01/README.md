# RECOVERY-INDEPENDENT-DEV-01 — Stage C / R1

Status: **READY FOR REVIEW** — implementation and synthetic tests only.
No SEMDEV-02 predictions, no model loading, no inference, no semantic evaluation.

Base commit: `9f58c5306a3b609f59b1cd3125b42412525a232b` (#124, Stage C).
Branch: `research/recovery-independent-dev-01`.
Worktree: `worktrees/recovery-independent-dev-01`.

## What R1 changed

| File | Change |
|---|---|
| `…/recovery-independent-dev-01/replay_candidate.py` | R1.1 executable adapter load; R1.2 two-phase baseline-first replay; R1.3 failure rows and partial evidence; R1.4 complete paired evidence and seal; no partial-dataset path |
| `…/recovery-independent-dev-01/test_replay_candidate.py` | R1.6 executable orchestration tests over a complete synthetic 240-row sealed baseline |
| `…/semdev-unowned-target-recovery-01/adapter.py` | R1.5 exact designated extractor origin; selected-index validation at the real adapter boundary |
| `…/semdev-unowned-target-recovery-01/test_adapter.py` | corrected `test_unexpected_module_origin_is_rejected` (same-hash copy must be rejected) |
| `…/recovery-independent-dev-01/evidence-r1/` | text-free R1 test logs, environment and parity note |
| `…/recovery-independent-dev-01/README.md` | this document |

The accepted #104 runner adaptation in `run_semdev.py`, the similarity
calculation, the Recovery decision rule, U-LONGEST, the extractor source, the
model identities and the MT/alignment pipeline are unchanged. The historical
#104/#121 evidence and the historical runner stay untouched.

## R1.1 — executable replay entry point

`replay_candidate.py` no longer uses `import adapter`. It loads the adapter from
the exact designated source
`experiments/06-integration/LEXICAL-EVAL/semdev-unowned-target-recovery-01/adapter.py`
under the private module name `recovery_independent_stage_d_adapter`:

- the path must equal the module constant before the file is read;
- the resolved path must be canonical;
- a module already registered under that private name must have the same exact
  origin, otherwise the load is refused;
- the loaded module's `__file__` origin is verified after execution.

The documented CLI therefore starts in a clean process with no test-side
`sys.path` edit and no `PYTHONPATH`. A same-named `adapter.py` in another
directory cannot stand in, even when it is first on `PYTHONPATH`.

## R1.2 — complete baseline-first validation

`replay()` is two strictly separated phases.

**Phase 1 — validate the entire saved baseline** (`load_baseline`), before
`recover_unowned_targets` is called even once:

1. `records.jsonl` must be the run's own records file and `--tensors` must be
   that run's `tensors/` directory.
2. A `fatal-error.json` marker means a fatally interrupted baseline and blocks
   replay.
3. The existing `SHA256SUMS` seal must be a complete, path-safe inventory of
   exactly the files present, and every listed payload must match its hash.
4. All 240 records must be present, strictly `SD02-0001…SD02-0240`, with unique
   IDs and the frozen input aggregate `67ef077b…b60fca`.
5. `summary.json` must agree with the records: 240 cases/records, extraction
   counts, ONNX call totals and cap, no clean-room claim, no replay model calls.
6. Every row's input identity is recomputed: sentence hash, tap span, source
   selection, input-record hash, model-input hash, method, policy, input mode.
7. Successful rows: tensor path `tensors/NNN.npz`, file hash vs the record and
   vs the seal, per-array dtype/shape/content hash, full adapter record
   validation, replayed mutual-ArgMax BPE links **and** word pairs equal to the
   saved ones, and the replayed extraction object equal to the saved extraction
   (span, linked/retained indices, punctuation trimming, status, abstention
   reason, primary translation).
8. The tensor directory must contain exactly the referenced files.

**Phase 2 — apply Recovery** only after the complete Phase 1 passed, then apply
the unchanged extractor to the candidate pairs.

The optional `limit` parameter and every other partial-dataset path are gone.
`replay()` either produces all 240 rows or raises; a failed write removes the
directory instead of leaving plausible partial evidence.

## R1.3 — upstream failures

- The unconditional “240 tensor files” requirement is removed.
- An explicit upstream `ERROR` row is valid with **no** tensor file (MT/probe
  failure) or with **partial** diagnostic tensors (for example feed tensors
  captured before an alignment failure).
- The row stays `ERROR` in both configurations and keeps its original reason in
  `baseline_extraction`, `candidate_extraction`, `baseline_reason` and
  `candidate_reason`; `added_edges` and `recovery_audit` stay empty.
- Available partial evidence is validated against its recorded identity: token
  lists against the tokenizer, BPE groups against their maps, pairs against
  their domains, `encoded_word_ids` shape, tensor path/file hash and per-array
  dtype/shape/content hash. Successful-row shapes are never required.
- A successful row with missing or corrupted evidence blocks replay.
- A sealed, complete 240-row baseline containing individual `ERROR` rows is
  accepted; an incomplete or fatally interrupted baseline is refused.

## R1.4 — complete paired evidence

`paired-records.jsonl` is a private, text-bearing artifact with all 240 rows.
Every successful row carries:

- exact input identity: sentence, `sentence_sha256`, tap, input-record hash,
  model-input hash, input mode, given span;
- unchanged source selection (`status`, selected span, tap indices, candidates);
- `selected_source_indices`, source/target tokens and MT text;
- original BPE links and word pairs, candidate word pairs, both pair digests;
- added edges, edges relevant to the selection, and the complete Recovery audit
  (every considered target, every BPE piece, cosine kind, ties, statuses);
- full baseline and candidate extraction objects (span, linked/retained
  indices, trimming, status, reason);
- actual baseline and candidate primary translations and their exact target
  offsets.

Failure rows preserve their explicit failure object in both configurations.
`SHA256SUMS` seals `paired-records.jsonl` and `paired-summary.json`; the
manifest records row counts, input identity, failure-reason histogram, evidence
digest and `bergamot_calls: 0`, `onnx_sessions: 0`, `models_loaded: 0`.

The evidence is text-bearing, so the output must be a new direct child of the
ignored private root `artifacts/RECOVERY-INDEPENDENT-DEV-01`. Nothing from the
paired evidence is published to GitHub.

## R1.5 — exact extractor origin

`load_extractor` now requires the exact designated canonical source:

- `path == EXTRACTOR_PATH` is checked **before** the file is read;
- the path must resolve to itself (no symlink, no `.`/`..` segment);
- only then is the SHA-256 pin checked and the verified bytes compiled;
- the post-execution `__file__` origin must be the designated path.

A same-hash copy in an arbitrary directory is rejected before execution. The
private module name `simalign_core_verified_by_adapter` is preserved so the
load cannot collide with the historical runner's own import.

## R1.6 — executable regression tests

`test_replay_candidate.py` builds a complete sealed synthetic baseline (240
rows, real NPZ files, real adapter and extractor code) and exercises the actual
orchestration path:

| Requirement | Test |
|---|---|
| direct CLI startup in a clean subprocess | `CleanProcessCliTestCase` (help, Phase 1 gate, designated adapter origin, foreign `PYTHONPATH` decoy) |
| complete successful paired replay | `test_complete_successful_paired_replay` |
| complete baseline with upstream ERROR without NPZ | `test_upstream_error_without_npz_is_preserved_in_both_configurations` |
| partial error tensors validated | `test_partial_error_tensors_are_validated_against_their_identity` |
| late corrupt tensor → zero Recovery calls | `test_late_corrupt_tensor_blocks_before_recovery`, `test_late_tensor_identity_mismatch_blocks_before_recovery` |
| late mismatched BPE links → zero Recovery | `test_late_mismatched_bpe_links_block_before_recovery` |
| late extraction offset/index mismatch → zero Recovery | `test_late_mismatched_extraction_offsets…`, `…indices…`, `…word_pairs…` |
| complete paired output with real translations and full evidence | `test_complete_paired_output_carries_actual_translations_and_extractions` |
| same-hash extractor copy rejected | `ExtractorOriginTestCase` |
| malformed selected indices incl. bool via the adapter path | `test_malformed_selected_indices_through_replay_are_rejected`, `test_bool_selected_index_is_rejected_by_the_extractor_path` |
| existing output not overwritten | `test_existing_output_is_not_overwritten` |

No test uses source-code string matching as a substitute for execution, and no
test loads a model, reads the corpus or touches the private archive.

## Tests actually run

Pinned environment:
`worktrees/aligner-compact-01/experiments/06-integration/LEXICAL-EVAL/aligner-compact-01/.venv-onnx/bin/python` (Python 3.11.14).

```
$PY -B -m unittest discover -s experiments/06-integration/LEXICAL-EVAL/semdev-unowned-target-recovery-01 -p 'test_*.py' -v
$PY -B -m unittest discover -s experiments/06-integration/LEXICAL-EVAL/recovery-independent-dev-01 -p 'test_run_semdev.py' -v
$PY -B -m unittest discover -s experiments/06-integration/LEXICAL-EVAL/recovery-independent-dev-01 -p 'test_replay_candidate.py' -v
```

Committed logs, exit codes, environment and the development parity summary are
in [`evidence-r1/`](evidence-r1/README.md).

## Stage D invocation (not authorized)

The runtime manifest is the canonical `run_semdev.manifest_identity()` object
serialised with the runner's own `json_bytes`; Stage D preparation writes it
from the same module so role pins cannot drift:

```
PY=/Users/gregorymatasov/Open Code Projects/ReaderHuider/worktrees/aligner-compact-01/experiments/06-integration/LEXICAL-EVAL/aligner-compact-01/.venv-onnx/bin/python
WORKTREE=/Users/gregorymatasov/Open Code Projects/ReaderHuider/worktrees/recovery-independent-dev-01
PRIVATE="$WORKTREE/artifacts/RECOVERY-INDEPENDENT-DEV-01"
STAGE_A=/Users/gregorymatasov/Downloads/HBE-300-run/private-evidence/SEMDEV-02-STAGE-A
mkdir -p "$PRIVATE/stage-d-input"
cd "$STAGE_A" && unzip -o SEMDEV-02-STAGE-A-INPUT.zip input.jsonl -d "$PRIVATE/stage-d-input"
"$PY" -B -c 'import sys; sys.path.insert(0, "'"$WORKTREE"'/experiments/06-integration/LEXICAL-EVAL/recovery-independent-dev-01"); import run_semdev as r; open("'"$PRIVATE"'/runtime-manifest.json","wb").write(r.json_bytes(r.manifest_identity()))'
"$PY" -B "$WORKTREE/experiments/06-integration/LEXICAL-EVAL/recovery-independent-dev-01/run_semdev.py" \
  --input "$PRIVATE/stage-d-input/input.jsonl" \
  --manifest "$PRIVATE/runtime-manifest.json" \
  --output "$PRIVATE/stage-d-run1" \
  --execution-mode stage-d-authorized
"$PY" -B "$WORKTREE/experiments/06-integration/LEXICAL-EVAL/recovery-independent-dev-01/replay_candidate.py" \
  --records "$PRIVATE/stage-d-run1/records.jsonl" \
  --tensors "$PRIVATE/stage-d-run1/tensors" \
  --output "$PRIVATE/replay1"
```

The replay output must be a new direct child of `$PRIVATE`; the command fails
closed otherwise. Stage D needs separate TL authorization and nothing here has
been executed against real data.

## Guarantees

- No real model inference occurred in R1: 0 Bergamot calls, 0 ONNX sessions,
  0 models loaded, no SEMDEV-02 predictions, no semantic evaluation, no gold.
- No dependency added.
- Published content: source, tests and this README only; no corpus text, no MT
  strings, no private evidence.
