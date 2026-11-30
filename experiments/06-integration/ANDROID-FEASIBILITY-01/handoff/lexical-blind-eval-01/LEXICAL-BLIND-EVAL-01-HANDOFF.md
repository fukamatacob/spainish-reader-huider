# LEXICAL-BLIND-EVAL-01 — execution-readiness handoff

**Status:** input-only runner frozen and demonstrated on the four synthetic
cases. Awaiting independent review. No blind dataset, gold, correctness labels or
extra inference was accessed.

## 1. Checkpoints

| Field | Value |
|---|---|
| Accepted repository checkpoint | `f0dce073f463a100da23e2ebf2045a3ff0e4a7b8` |
| Accepted Android implementation | `a8a285450961f74fe14c7660842ec13f34abb6ae` |
| Input-only runner commit | `75a7cf27ca824a72653a606e0b0f5832163c0c5a` |
| Runner tree | `322bde2bf66f343a884a42663f107ff481cfd055` |
| Runner diff from accepted HEAD | 1 file, +155 lines: `MainActivity.java` |
| Branch / worktree | `research/android-feasibility-01` / `worktrees/android-feasibility-01` |

`ANDROID-FEASIBILITY-01` and `FV-FIX-01` are recorded as **ACCEPTED** in
`docs/PROJECT_STATE.md`. Owner practical-performance acceptance remains separate
and is not functional evidence.

## 2. Frozen runner

| Field | Value |
|---|---|
| APK | `artifacts/ANDROID-FEASIBILITY-01/reader-huider-android-eval-readiness.apk` |
| APK SHA-256 | `7b28cf9c9d1bb3d27d444e7565ce8eb067448f06d9f658a6891e1c179c3f4bba` |
| APK bytes | 1,018,456,661 |
| Package | `net.awkay.spanishreader.diagnostic` |
| ABI | arm64-v8a only |
| Bergamot source | `9271618ebbdc5d21ac4dc4df9e72beb7ce644774`; submodules verified |
| NDK / CMake | `28.2.13676358` / `3.31.6` |
| ONNX Runtime | `1.22.0` |
| Native library in APK | `7329d6f5d1d93b38d5ba22a2b87d7f59f556c846965970ee732a9779556386e9` (16 KB-page aligned) |

Frozen asset identities are in `frozen-artifacts.json`; the actual APK asset
bytes are listed in `apk-assets-SHA256SUMS.txt`. Model, tokenizer and inventory
hashes match the accepted values:

- Bergamot model `4aed7734…`, vocab `5ae254fa…`, shortlist `e2610211…`;
- SimAlign INT8 `41c0e6ff…`, FP32 `21dac1f6…`;
- tokenizer/vocab/tokenizer-config `f4a4d5bf…`, `fe0fda7c…`, `0f6d13e6…`;
- inventory projection `3f5f94e3…` from `inventory-U.json`
  `89f8da5a…` (91,212,903 bytes, 92,365 sequences).

The runner APK contains an empty parity fixture; it contains **no** expected
outputs, references, labels or gold. The private evaluator input is supplied only
through Android's document picker at run time.

## 3. Input-only path

Accepted input JSONL record:

```json
{"case_id":"case-001","sentence":"El niño come pan.","tap":{"surface":"niño","start_utf16":3,"end_utf16":7}}
```

Only those keys are allowed. Each run reads the file, executes the selected
configuration through the existing `Pipeline`, writes candidate-level evidence
and does not require or read expected outputs.

Candidate mapping:

- A → evaluation candidate **A** (`candidates.A`);
- B-INT8 → evaluation candidate **B** (`candidates.B`);
- B-FP32 → evaluation candidate **C** (`candidates.B`).

Native output is not substituted when Candidate B/C abstains or errors. Every
record carries `evaluation_candidate`, `input_only: true`, source sentence/hash,
original tap, selected source span, MT/hash, candidate status, target span,
primary translation, abstention reason/error and raw B/C pairs where available.

## 4. Synthetic execution-readiness smoke

The four accepted synthetic cases (input only: `case_id`, `sentence`, `tap`) were
run for A, B and C. Input SHA-256:
`0c7b689bedaf0aed74ed9db200d825405aea3eda0b3c42979bca31fa6faf5787`.

- 4 cases × 3 configurations = 12 candidate records.
- **12/12 matched the accepted Android records** for sentence, sentence hash,
  tap, selected source span, MT text/hash and candidate status/span/primary/
  abstention/error/pairs.
- No model inference beyond these four cases was performed.
- App export path produced:
  `synthetic-smoke-export.zip` with `run.json`, `measurements.csv`,
  `results.jsonl`, `diagnostics.json`, `summary.json`; SHA-256
  `7c1eb0c7ebbefc4683f6a376b05377a45e4795c4bd79ccaa3023bba2a0e0c04c`.

Detailed comparison: `synthetic-smoke-comparison.json` and
`synthetic-smoke-table.md`. Actual records: `synthetic-smoke-results.jsonl`.

## 5. Independent evaluator procedure

1. Install the frozen APK only after verifying the SHA-256 above.
2. Keep the private input JSONL on the evaluator's device; do not send it to the
   development agent.
3. Select A, tap **Run input-only evaluation file (JSONL)**, choose the private
   file, wait for completion.
4. Repeat for B-INT8 and B-FP32 with the same private file.
5. Tap **Export diagnostic ZIP**, save it, and return that ZIP. The exported
   records contain actual candidate-level outputs and raw evidence; no gold is
   required or read.
6. No USB/ADB/root/developer options or network are needed.

Full instructions: `EVALUATOR-RUNNER.md`.

## 6. Scope and limitations

- No blind dataset creation/access, gold creation/access, scoring, tuning,
  candidate elimination, new heuristics, production integration or performance
  benchmarking.
- Only four synthetic cases were executed for readiness; the 104/114 suites were
  not run in this task.
- The output is a candidate-level execution record, not a linguistic correctness
  judgement.
- Owner performance acceptance is separate from this functional/readiness work.

## 7. Handoff contents

- `EVALUATOR-RUNNER.md`
- `frozen-artifacts.json`
- `apk-assets-SHA256SUMS.txt`
- `synthetic-input-only.jsonl`
- `synthetic-smoke-results.jsonl`
- `synthetic-smoke-comparison.json`
- `synthetic-smoke-table.md`
- `synthetic-smoke-export.zip`
- `submodule-check.txt`
- `SHA256SUMS`

Stop for independent review before any blind evaluation.
