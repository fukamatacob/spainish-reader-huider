# ANDROID-FEASIBILITY-01 — FV-FIX-01 handoff

**Status:** bounded contract/UTF-8/identity fix complete. Functional verification
re-run on the ARM64 emulator. Awaiting independent review; no candidate selected.

## 1. Checkpoint

| Field | Value |
|---|---|
| Review base HEAD | `a1a4bc427408fcdf75a3162a3e3ebb293cc4d5ef` |
| Fix commit | `a8a285450961f74fe14c7660842ec13f34abb6ae` |
| Fix tree | `0eac0e441b11dec03db2af19cc7517e22f815603` |
| Branch | `research/android-feasibility-01` |
| Diff | 10 files, 444 insertions, 110 deletions; all under the Android experiment; no production integration |
| Post-fix APK (104 cases) | SHA-256 `dbecbfbd5abcab67b03779b4b2131b9efc3163f15ecc39f5fb0b19499a407d0e`; 1,018,456,661 bytes |
| Post-fix edge APK (114 cases) | SHA-256 `b80084f3c7344da5b3f23e5ff309dbe7c779f2512922d6b90281e83f17e16a1c`; 1,018,456,661 bytes |
| Owner-reported performance APK | `44ff12f24132f300f4ee5afc78f42a478782f91727a033ada7d95f6222b560a7`; performance acceptance only |

Owner practical-performance acceptance remains valid and separate. No
performance benchmark, phone test, candidate elimination or architecture
selection was performed.

## 2. Fixes

### 2.1 Error contract

- Input text and UTF-16 tap boundaries are validated before `substring()`:
  null/empty text, negative/out-of-bounds ranges and surrogate-pair splits are
  rejected explicitly.
- Candidate A is initialized before validation; Candidate B is initialized before
  any early failure when enabled. Both explicitly record ERROR.
- `Candidate.markError()` clears target span, primary translation, abstention
  reason and pair arrays. ERROR records never carry stale success fields.
- Native extraction is isolated from SimAlign extraction. A SimAlign exception
  marks Candidate B ERROR and leaves a valid Native result intact.
- Candidate-level ERROR and ABSTAIN are distinct. Top-level status is OK if any
  enabled candidate is OK; otherwise ABSTAIN if any is ABSTAIN; otherwise ERROR.
- The parity harness now catches per-case failures, records them, and continues
  with later independent cases. `VERIFY-HARNESS-NPE-01` is closed.

### 2.2 JNI Unicode contract

- Replaced Modified UTF-8 `GetStringUTFChars`/`NewStringUTF` with explicit
  standard UTF-8 conversion over UTF-16 code units (`jchar`).
- Strict surrogate handling: unpaired surrogates and malformed UTF-8 are
  rejected, never silently replaced or normalized.
- `Pipeline` now checks `native source_text == Java sentence` before consuming
  any native token byte offset.
- Native token byte ranges are validated as UTF-8 boundaries inside
  `source_text`.

### 2.3 Asset and build identity

- The app verifies the actual U-inventory projection before use:
  - projection SHA-256 `3f5f94e3faca733fa25f7d586c461cdec842fca2f434d68192ce1532c0c4a18e`;
  - normative source `inventory-U.json` SHA-256
    `89f8da5a74a997662dc0c6ac55519bc68329afe6b094b269321c9e54ea05e8ae`,
    91,212,903 bytes, 92,365 sequences.
  - The previous `07bf8e…` field referred to the 2.1 GB source DB, not the
    inventory JSON; it is corrected here.
- `reference/project_inventory.py` deterministically reproduces the projection
  (NFC + Python `str.casefold`, single-space token join, sorted unique
  sequences). The app verifies both the projection SHA and its manifest.
- Java normalization now uses Android ICU full Unicode casefold after NFC,
  replacing the incomplete `toLowerCase` + manual replacements.
- `native/build_android.sh` now resolves the worktree/SDK paths correctly and
  verifies the pinned `.bergamot-src` HEAD and recorded submodule gitlinks before
  building. It does not silently replace a mismatched checkout.
- Accepted Bergamot/SimAlign/tokenizer identities are unchanged.

## 3. Verification

### 3.1 Post-fix 104-case suite

The 104 accepted cases (100 development + 4 synthetic) were run once for A,
B-INT8 and B-FP32 after the patch through the real Android pipeline.

**Post-fix predictions are identical to the accepted current Android
predictions: 312/312 rows, 0 differences** (machine translation, selection,
candidates, status, source/target BPE).

Desktop parity remains as previously accepted and is not tuned:

| Config | Total | OK | ABSTAIN | ERROR | Functional desktop parity | MT parity | Selection parity | Raw pair parity |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| A | 104 | 97 | 7 | 0 | 102/104 | 102/104 | 104/104 | n/a |
| B-INT8 | 104 | 94 | 10 | 0 | 103/104 | 102/104 | 104/104 | 95/104 |
| B-FP32 | 104 | 93 | 11 | 0 | 103/104 | 102/104 | 104/104 | 103/104 |

Known platform-specific differences remain individually in
`android-predictions-104-postfix.jsonl`, `differences-accepted.md` from the accepted functional handoff and `postfix-vs-accepted.json`. No difference was hidden in an
aggregate.

### 3.2 Negative/edge suite

The post-fix edge APK ran 114 cases (104 accepted + 10 targeted) for A, B-INT8 and
B-FP32. All three sessions completed; **0 harness errors**.

| Case | Result |
|---|---|
| `NEG-EMPTY` | all candidates ERROR: `input text is empty`; span/primary/reason null |
| `NEG-TAP-NEG` | all candidates ERROR: tap range outside UTF-16 text |
| `NEG-TAP-OOB` | all candidates ERROR: tap range outside UTF-16 text |
| `NEG-SPLIT-SURROGATE` | all candidates ERROR: tap range splits UTF-16 surrogate pair |
| `NEG-LONG` | A OK (no artificial SimAlign limit); B/C Candidate B ERROR `BPE sequence exceeds 512`, no truncation; A result preserved and top status OK |
| `EDGE-VALID-AFTER-REJECT` | OK for A/B/C immediately after the rejected surrogate case |
| `EDGE-SUPP-BEFORE` | OK for A/B/C; source `😀 El niño…`, target `child` |
| `EDGE-SUPP-INSIDE` | OK for A/B/C; A target `child 😀`; B/C target `child` (model difference, not a crash) |
| `EDGE-SUPP-AFTER` | OK for A/B/C; target `child` |
| `EDGE-COMBINING` | OK for A/B/C; NFD `niño` → `child` |

All ERROR candidates have null target span, primary and abstention reason. Each
case produced a persisted record; later cases continued.

### 3.3 Tests and build identity

- Accepted Python suites: lexical-candidate-runner 35 OK, aligner-compact 14 OK,
  mwe-source 15 OK.
- No diagnostic Android JVM/instrumentation test sources exist; the in-app
  automated 104-case and 114-case suites are the Android checks.
- `native/build_android.sh` source/toolchain verification passed for pinned
  commit `9271618…` and all recorded submodule gitlinks.
- Native library:
  - pre-strip `1a600710a30d8f7bd667188b7c9ff0ca6f67b153773832a69438b161aa20eb82`;
  - APK-stripped `7329d6f5d1d93b38d5ba22a2b87d7f59f556c846965970ee732a9779556386e9`;
  - 16 KB-page aligned (`0x4000`).

## 4. Limitations

- Emulator-only functional evidence; not physical-device measurements.
- Development/synthetic cases are not independent linguistic gold; OK coverage
  is arithmetic and not correctness.
- For B/C over-limit input, Candidate B is ERROR while top-level status can be OK
  because Native A is OK. Candidate-level evidence remains explicit.
- For `EDGE-SUPP-INSIDE`, B/C SimAlign extraction drops the supplementary
  character inside the selected span; A retains it. This is reported as model
  behavior, not silently normalized.
- Owner performance acceptance is recorded by the technical lead, not
  independently verified, and is not functional evidence.
- No blind/gold input was accessed.

## 5. Handoff contents

Local ZIP:
`…/handoff/fv-fix-01/ANDROID-FEASIBILITY-01-FV-FIX-01.zip`

It contains `run.json`, `summary.json`, `comparison.json`,
`comparison-table.md`, `postfix-vs-accepted.json`, post-fix and accepted Android
predictions, desktop references, native probe evidence, negative/edge results,
test logs, build/submodule verification and `SHA256SUMS`.

Stop for independent review. After acceptance, the next gate is the independent
linguistic evaluation, not another mobile feasibility experiment.
