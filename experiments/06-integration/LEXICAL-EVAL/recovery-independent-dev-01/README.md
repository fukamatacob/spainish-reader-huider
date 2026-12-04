# RECOVERY-INDEPENDENT-DEV-01 — Stage C

Status: READY FOR REVIEW — implementation and synthetic tests only.
No SEMDEV-02 predictions, no model loading, no inference, no semantic evaluation.

Base checkpoint: `76d5a0a81b6a923d3b517e2a05d27ba64b123d17` (#121, frozen candidate).
Branch: `research/recovery-independent-dev-01`.

## What changed

| File | Change |
|---|---|
| `…/semdev-unowned-target-recovery-01/adapter.py` | C1 verified extractor loading, C2 map/pair validation, C3 complete diagnostics, C4 algorithm unchanged |
| `…/semdev-unowned-target-recovery-01/test_adapter.py` | 26 original tests kept, 20 new hardening tests |
| `…/recovery-independent-dev-01/run_semdev.py` | mechanically adapted copy of the accepted #104 runner |
| `…/recovery-independent-dev-01/replay_candidate.py` | model-free paired replay with a strict baseline-first gate |
| `…/recovery-independent-dev-01/test_replay_candidate.py` | 15 synthetic runner tests |
| `…/recovery-independent-dev-01/README.md` | this document |

The historical #104 runner, the #104/#121 evidence and the extractor source are untouched.

## C1 — verified extractor loading

`load_extractor()` replaces the previous `sys.path` import:

- the module is rejected if it is already in `sys.modules`;
- the path must be canonical (`Path.resolve(strict=True) == path`), so symlinks and `.` segments fail;
- the bytes are checked against `cae79b31…d080` **before** execution;
- the verified bytes are compiled with `exec(compile(...))`, so no import path and no bytecode cache can substitute a different module;
- the loaded module's `__file__` origin is verified after execution.

Proven by tests that write a marker file into a decoy module and assert the marker is never created.

## C2 — input validation

New `validate_word_map()` validates every BPE-to-word map before any indexing:

- rejects `bool`, `float`, `str` and other non-`int` indices (`type(x) is int`);
- rejects negative and out-of-range word indices;
- rejects an empty map and any map that does not cover every word;
- rejects a `source_post_slice` / `target_post_slice` shape that disagrees with its map;
- `mutual_argmax()` now validates both maps and their declared word counts;
- `recover_unowned_targets()` validates both maps before touching the similarity matrix.

Existing frozen-record validation (hashes, tensor identities, tokenization, pair digests) is unchanged.

## C3 — complete diagnostic evidence

The recovery loop no longer breaks at the first failing BPE piece. For every considered unowned lexical target it retains one row per piece, each with `max_cosine`, `max_cosine_kind`, `tie_source_pieces`, `tie_source_words` and a per-piece `status`.

- `reason` remains the **first** failure in ascending piece order, so rejection precedence is unchanged.
- `reasons_all` records every observed failure for rejected targets.
- Punctuation and owned targets are still skipped, and neither can gain an owner.
- `max_cosine` is explicitly documented as the transformed SimAlign similarity `(cosine_similarity + 1) / 2`, not raw cosine.

Accepted edges and extraction outcomes are unaffected: the decision still depends only on whether the owner set is exactly one lexical word with no failures.

## C4 — immutable algorithm

Unchanged and covered by parity tests:

- `(cosine_similarity + 1) / 2` with no distortion;
- exact tie handling (`np.flatnonzero(column == maximum)`);
- strictly positive transformed similarity;
- globally unowned lexical targets only;
- unanimous source-word ownership across all pieces of a target;
- lexical source owners only;
- every original edge preserved, one simultaneous pass, no chains;
- unchanged source selection and unchanged extractor.

## Runner (Stage D preparation)

`run_semdev.py` is the accepted #104 runner with a small, auditable diff:

| Field | #104 | new |
|---|---|---|
| `INPUT_SHA256` | `bb1750fb…` | `67ef077b…b60fca` (authoritative #122 hash) |
| `COUNT` | 120 | 240 |
| `PRIVATE` | `artifacts/ARGMAX-SEMDEV-BASELINE-01` | `artifacts/RECOVERY-INDEPENDENT-DEV-01` |
| `AUTHORIZATION` | `stage-b-authorized` | `stage-d-authorized` |
| `SCHEMA` | `argmax-semdev-runtime-v1` | `recovery-independent-dev-runtime-v1` |
| case IDs | any | additionally required to be `SD02-####` |

Everything else — pins, probe, tokenizer bundle, ONNX parameters, mutual ArgMax, extraction, sealing — is byte-identical to the accepted runner.

`replay_candidate.py` performs the paired comparison:

1. loads and identity-checks the baseline records;
2. refuses to continue unless all 240 inputs are accounted for and every row has an `OK`/`ABSTAIN`/`ERROR` status;
3. rejects any existing output directory;
4. keeps upstream `ERROR` rows as failures in **both** configurations, never removing them from denominators;
5. replays baseline pairs from saved vectors and requires them to equal the saved pairs;
6. applies the fixed Recovery adapter and extracts the candidate with the unchanged extractor;
7. records hashes and counts, and asserts `bergamot_calls: 0`, `onnx_sessions: 0`, `models_loaded: 0`.

It also refuses an injected provider, so no synthetic double can leak into a real run.

## Tests

Run from the pinned environment:

```
PY=/Users/gregorymatasov/Open Code Projects/ReaderHuider/worktrees/aligner-compact-01/experiments/06-integration/LEXICAL-EVAL/aligner-compact-01/.venv-onnx/bin/python
$PY -m unittest discover -s experiments/06-integration/LEXICAL-EVAL/semdev-unowned-target-recovery-01 -p 'test_*.py' -v
$PY -m unittest discover -s experiments/06-integration/LEXICAL-EVAL/recovery-independent-dev-01 -p 'test_*.py' -v
```

Coverage of the required Stage C list:

- wrong extractor identity rejected before execution;
- preloaded module and unexpected origin rejected;
- negative, out-of-range, non-integer and bool map indices rejected;
- missing map coverage rejected;
- invalid source selection rejected;
- malformed pair records rejected;
- NaN/Inf and incompatible shapes rejected;
- complete audit retained after an early rejecting piece;
- rejection precedence unchanged;
- old/new Recovery decision parity on synthetic inputs;
- original pairs preserved;
- candidate extraction uses the unchanged extractor;
- SEMDEV-02 hash, count and ID namespace validated;
- runtime role/hash/origin validated;
- shared baseline and candidate input contract;
- explicit failure propagation;
- no candidate processing before complete baseline validation;
- output overwrite rejection.

No test loads a model, reads the corpus or touches the private archive.

## Proposed Stage D invocation

```
$PY -B experiments/06-integration/LEXICAL-EVAL/recovery-independent-dev-01/run_semdev.py \
  --input <private>/SEMDEV-02-STAGE-A/input.jsonl \
  --manifest <generated runtime manifest> \
  --output <private>/artifacts/RECOVERY-INDEPENDENT-DEV-01/stage-d-run1 \
  --execution-mode stage-d-authorized
$PY -B experiments/06-integration/LEXICAL-EVAL/recovery-independent-dev-01/replay_candidate.py \
  --records <run>/records.jsonl --tensors <run>/tensors \
  --output <private>/artifacts/RECOVERY-INDEPENDENT-DEV-01/replay1
```

Stage D needs separate TL authorization; nothing here has been executed against real data.

## Resource estimate (Stage D, not executed)

- 240 paired Bergamot+ONNX forward passes at the #104 cost model (120 cases took ~2 min of alignment work).
- Tensor archive: 120 NPZ files for SEMDEV-01 occupied ~51 MB; 240 should be ~100–110 MB.
- Peak RSS dominated by the 426 MB INT8 ONNX model, unchanged from #104.
- Disk for one private run directory: ~120 MB including probe output and records.

## Guarantees

- No real model inference occurred in Stage C.
- Worktree clean apart from the new/modified files above.
- No dependency added.
- Repository policy: source, tests and this README only; no corpus text, no MT strings, no gold.
