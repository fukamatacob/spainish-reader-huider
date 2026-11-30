# LEXICAL-BLIND-EVAL-01 / INPUT-FIX-01 — handoff

**Status:** input-integrity contract fixed; four-case synthetic smoke re-run;
awaiting independent review. No blind dataset, gold, scoring or extra linguistic
inference was accessed.

## 1. Checkpoints

| Field | Value |
|---|---|
| Review base HEAD | `08c470f01d9a285e1ebc4f38790c6b5f5913c19a` |
| Input-only runner base | `75a7cf27ca824a72653a606e0b0f5832163c0c5a` / tree `322bde2b…` |
| INPUT-FIX-01 commit | `2cd640810fa6f1552f3e43ba5aae07af2b2d54cb` |
| INPUT-FIX-01 tree | `ef9e28c6e01ce96797dcb67bfebf010862ac1b1f` |
| Diff | 2 files, 190 insertions, 43 deletions: `MainActivity.java`, `Export.java` |
| Branch / worktree | `research/android-feasibility-01` / `worktrees/android-feasibility-01` |

`ANDROID-FEASIBILITY-01` and `FV-FIX-01` remain **ACCEPTED**. Owner
practical-performance acceptance remains separate and is not functional
evidence.

## 2. Frozen runner

| Field | Value |
|---|---|
| APK | `artifacts/ANDROID-FEASIBILITY-01/reader-huider-android-input-fix.apk` |
| APK SHA-256 | `ba5797798b5b4824a2b3cd88d91d8a46f0a43ede19332a295f7eeef7c855f3a7` |
| APK bytes | 1,018,456,661 |
| Package | `net.awkay.spanishreader.diagnostic`; arm64-v8a |
| Bergamot source | `9271618ebbdc5d21ac4dc4df9e72beb7ce644774`; submodules verified |
| NDK / CMake | `28.2.13676358` / `3.31.6` |
| ONNX Runtime | `1.22.0` |
| Native library in APK | `7329d6f5…` (16 KB-page aligned) |

Frozen asset identities are in `frozen-artifacts.json` and
`apk-assets-SHA256SUMS.txt`. Models, tokenizer and inventory identities are
unchanged; the inventory projection is `3f5f94e3…` from `inventory-U.json`
`89f8da5a…` (91,212,903 bytes, 92,365 sequences). `Export.java` now records
`89f8da5a…` as `u_inventory_source_sha256`; the old `07bf8e…` value was the
2.1 GB source DB, not the inventory JSON.

The APK contains an empty parity fixture and no expected outputs, references,
labels or gold. Private input is supplied only through Android's document
picker.

## 3. Input-integrity contract

The complete file is read as raw bytes, hashed, strictly decoded and fully
validated **before** `ensureLoaded()` or any `Pipeline.process()` call.

Required and enforced:

- standard UTF-8 using a REPORT decoder; malformed bytes reject the batch;
- exactly `case_id`, `sentence`, `tap`, and exactly `surface`,
  `start_utf16`, `end_utf16` inside `tap`;
- exact types; offsets must be JSON integers, not strings or doubles;
- non-blank unique case IDs;
- non-blank sentence;
- integer UTF-16 bounds and non-split surrogate boundaries;
- `tap.surface` exactly equals `sentence.substring(start,end)`;
- no trimming, normalization, coercion or correction of values;
- input SHA-256 is calculated from the original file bytes, not re-encoded
  text;
- any validation error rejects the entire batch with explicit line diagnostics
  and `cases: 0`; no model load, asset extraction or inference occurs.

Execution error counting uses only the selected evaluation candidate:

- A → `candidates.A`;
- B-INT8 → `candidates.B`;
- B-FP32 → `candidates.B` (evaluation candidate C).

Top-level pipeline status is never used as candidate status.

## 4. Targeted validation evidence

Three invalid files were imported into a fresh app data set before the smoke:

| File | Bytes | SHA-256 | Result |
|---|---:|---|---|
| `invalid-structural.jsonl` | 772 | `f1c2a2f2…` | rejected: 6 diagnostics |
| `invalid-utf8.jsonl` | 105 | `c1145b3c…` | rejected: invalid standard UTF-8 |
| `invalid-surrogate.jsonl` | 112 | `65336888…` | rejected: tap splits a UTF-16 surrogate pair |

Structural diagnostics covered: surface mismatch, blank case ID, duplicate case
ID, non-integer offset type, extra key and out-of-range UTF-16 tap. Rejected
sessions have `cases: 0`, no `load` stage, and appeared before any
`files/diagnostic-assets` directory or measurement/result rows existed.

These exact input SHA-256 values are from the original bytes and match the
sessions. Evidence: `rejected-sessions.jsonl`, `input-validation-evidence.json`.

Candidate-level error counting was verified with one targeted over-limit B-INT8
case (`candidate-error-input.jsonl`, 600 words):

- top-level status: **OK**;
- Native A: **OK**;
- SimAlign B: **ERROR** (`BPE sequence exceeds 512`, no truncation);
- evaluation candidate B status: **ERROR**;
- session `errors`: **1**.

This is one targeted contract check, separate from the four-case smoke.
Evidence: `candidate-error-sessions.jsonl`, `candidate-error-result.jsonl`.

## 5. Four-case synthetic smoke

Input: `synthetic-input-only.jsonl`, SHA-256
`0c7b689bedaf0aed74ed9db200d825405aea3eda0b3c42979bca31fa6faf5787`.

- 4 cases × A/B/C = 12 records.
- All 12 matched the accepted Android records for sentence/hash, tap, selection,
  MT/hash and candidate status/span/primary/abstention/error/pairs.
- No expected outputs or gold were used.
- Export ZIP: `input-fix-smoke-export.zip`, SHA-256
  `1892eb16e77d0015736259b7f041066ba10bf57f2ef6ee4ee9ce8f41eb62c2f0`;
  it contains the required five files.

Evidence: `input-fix-smoke-results.jsonl`,
`input-fix-smoke-comparison.json`, `input-fix-smoke-table.md`.

## 6. Evaluator documentation correction

`EVALUATOR-RUNNER.md` now requires:

- clean uninstall/clear of any previous diagnostic build before installing the
  frozen APK;
- private input and gold remain on the evaluator's device;
- the full prediction export goes directly to the independent
  evaluator/technical lead, never to the development agent;
- only a redacted subset explicitly approved by the evaluator may be used for
  implementation diagnosis.

## 7. Scope and limitations

- No blind dataset/gold creation or access, scoring, tuning, candidate
  elimination, production integration, performance testing or phone testing.
- No 104/114-case reruns. The four synthetic cases were run once for A/B/C, plus
  one targeted candidate-error probe.
- Output is candidate-level execution evidence, not linguistic correctness.
- Owner performance acceptance is separate.

## 8. Handoff contents

- `EVALUATOR-RUNNER.md`
- `frozen-artifacts.json`
- `apk-assets-SHA256SUMS.txt`
- `synthetic-input-only.jsonl`
- `input-fix-smoke-results.jsonl`, sessions, measurements, comparison, table
- `input-fix-smoke-export.zip`
- `invalid-structural.jsonl`, `invalid-utf8.jsonl`, `invalid-surrogate.jsonl`
- `rejected-sessions.jsonl`, `input-validation-evidence.json`
- `candidate-error-input.jsonl`, `candidate-error-sessions.jsonl`,
  `candidate-error-result.jsonl`
- `submodule-check.txt`, `SHA256SUMS`

Stop for independent review before any blind evaluation.
