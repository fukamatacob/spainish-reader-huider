# ANDROID-FEASIBILITY-01 — functional verification handoff

**Status:** functional verification complete on the ARM64 emulator. No
candidate selected or eliminated. Owner practical-performance acceptance is
recorded separately and is **not** functional evidence.

**Date:** 2026-12-01

## 1. Checkpoint

| Field | Value |
|---|---|
| Desktop baseline | `1f865ef2ce824f31abf2c929e941ced1cc32a3cd` |
| Android implementation code commit | `267b41ad535ae003198f119892aed2a9eb9c965a` |
| Android implementation tree | `01301f9086679a5ac412ac6d5c056587e891784c` |
| Branch | `research/android-feasibility-01` |
| Worktree | `worktrees/android-feasibility-01` |
| Owner-reported APK (performance acceptance only) | SHA-256 `44ff12f24132f300f4ee5afc78f42a478782f91727a033ada7d95f6222b560a7`; 1,066,173,723 bytes; 44ff build was the multi-ABI diagnostic package reported in the owner addendum |
| Current owner diagnostic APK | SHA-256 `e6dba1f79c781d71f2b357dcdec0de0f80b3d0b89a42a1300781cc0ac7f8f45e`; 1,009,151,812 bytes; arm64-only packaging, same app/native code |
| Functional verification APK (104 cases) | SHA-256 `ceebecaae103c54e58255aa435c83020ac79432e3d773e68fe333f79c2cfc7ab`; 1,009,193,616 bytes |
| Malformed-input probe APK (106 cases) | SHA-256 `216190783e77c8a76c33eb50a57fe9dd37dc3318dab0e03e8c1a0023821ebac9`; 1,009,193,822 bytes |
| Implementation diff | `1f865ef..267b41a`: 46 files, 5,583 insertions, 1 deletion; all new `experiments/.../ANDROID-FEASIBILITY-01/` files plus `docs/PROJECT_STATE.md`; no production code |

The owner-reported APK and the verification APKs are **not** the same artifact.
The verification APKs use the same implementation code and differ only in the
local parity fixture (104 or 106 cases) and, for the owner APK history, the arm64
ABI filter. The functional results below are from the 104-case verification APK.

### Model and tokenizer identities

- Bergamot model `4aed7734152ae0045d1a69ae49c86cfda18f53c61f90e95e1d1de1c7c7c3b033`.
- Bergamot vocab `5ae254fa9b15aa182e70fd2a6186b1333c63a29a48043a9224c6aa4fcac058ad`.
- Bergamot shortlist `e2610211d3b9577d012638fe7e7e74ed7b4b708ce96b9e792e67c282a6492daa`.
- SimAlign INT8 `41c0e6ffd8386b746c900a971f04b172b64b922e503e6bfaf19d0a35ebc2594c`.
- SimAlign FP32 `21dac1f68fb5792c6767c9dbefe0a8443680b53451c61fa5e5b1c2241a3453f7`.
- SimAlign vocab/tokenizer/tokenizer-config:
  `fe0fda7c425b48c516fc8f160d594c8022a0808447475c1a7c6d6479763f310c`,
  `f4a4d5bf7301717e261fafbe26e1eb967f6ba4cb3ae0ab7a29f4642ec229f386`,
  `0f6d13e6f4da6f9e24f22ada6bc3be571123d858d7c0c05a8a7cd55a9c23c2e8`.

## 2. Owner acceptance (separate)

Recorded by the technical lead, not independently verified by the coordinator:
the owner installed the diagnostic APK on a Samsung Galaxy S25 Plus and manually
tested all three configurations; all models load, latency is comfortable, and
there were no crashes/stability problems. The owner accepts practical
performance for reading.

This is user acceptance of practical performance only. It is not an instrumental
benchmark and not functional or linguistic evidence. Remaining mandatory
performance benchmarking, cold-run measurements, memory profiling, energy
measurements and sustained reading diagnostics are cancelled by the technical
lead and are **not** part of this handoff.

## 3. Fixtures and method

- 100 accepted development cases (`input-tap-only-100.jsonl`) plus 4 accepted
  synthetic cases = **104 cases**.
- All three configurations were run through the real Android pipeline
  (JNI Bergamot + ONNX Runtime arm64) in one app process, with configuration
  switching between runs.
- The app's existing parity harness was used; no new testing framework and no
  algorithm change.
- Expected outputs:
  - A: accepted Native + U-LONGEST desktop predictions.
  - B: accepted INT8 ArgMax + U-LONGEST desktop predictions.
  - C: accepted FP32 ArgMax + U-LONGEST desktop predictions.
- Per-case checks: source text/tap/selection, MT text, candidate status, target
  span, primary translation, abstention reason, and raw B/C pair arrays.
- Raw A evidence was also captured with the existing arm64 `bergamot_probe`
  on the same 104 inputs (`native-probe-104.jsonl`).
- The APK declares no `INTERNET` permission; all Android runs used no network.
- 104 repeated requests were executed per configuration, with A -> B -> C
  configuration switching in one app process; no crash or ANR occurred during
  the valid-case runs.

No blind/gold input was accessed. No model, tokenizer, algorithm, quantization
or production code was changed.

## 4. Comparative development results

104 cases: 100 development + 4 synthetic. OK coverage is arithmetic; it is
**not** linguistic correctness.

| Configuration | Total | OK | ABSTAIN | ERROR | OK coverage | Functional desktop parity | MT parity | Selection parity | Raw pair parity |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| A | 104 | 97 | 7 | 0 | 93.3% | 102/104 | 102/104 | 104/104 | n/a |
| B-INT8 | 104 | 94 | 10 | 0 | 90.4% | 103/104 | 102/104 | 104/104 | 95/104 |
| B-FP32 | 104 | 93 | 11 | 0 | 89.4% | 103/104 | 102/104 | 104/104 | 103/104 |

Android pairwise prediction differences (status/span/primary):

| Pair | Prediction differences | Selected-span differences | Abstention differences |
|---|---:|---:|---:|
| A vs B-INT8 | 35 | 35 | 11 |
| B-INT8 vs B-FP32 | 1 | 1 | 1 |
| A vs B-FP32 | 36 | 36 | 12 |

Desktop reference pairwise differences: A vs B 36, B vs C 1, A vs C 37.
The one-case reduction for A vs B/C on Android is explained by `GEN-0045` below.

## 5. Differences (individually reported)

### A

- `GEN-0023`: MT only. Android `…before engaging in silent film.`; desktop
  `…before engaging in silent filmmaking.` Candidate status/span/primary are
  identical (`OK`, `had`).
- `GEN-0045`: target span/primary. Android `sought` (`18..24`); desktop
  `being sought` (`12..24`). MT and status are identical. The Android arm64
  native probe reproduces the Android span exactly; this is a platform
  alignment-argmax difference against the desktop reference.
- `GEN-0069`: MT and target span. Android `All beginnings are difficult…`;
  desktop `All the beginnings are difficult…`. The shorter MT shifts the
  identical surface `you will get it` from desktop `55..70` to Android
  `51..66`.

### B-INT8

- `GEN-0023`: same MT difference as A. Candidate result is identical.
- `GEN-0069`: same MT difference; target span `it` shifts with the MT
  (`64..66` Android vs `68..70` desktop). Status/primary remain `OK`/`it`.
- Raw pair arrays differ on 9/104 cases: `GEN-0012`, `GEN-0028`, `GEN-0030`,
  `GEN-0050`, `GEN-0056`, `GEN-0069`, `GEN-0076`, `GEN-0097`, `GEN-0119`.
  Eight have identical status/span/primary and differ only in raw word-pair
  evidence; `GEN-0069` also has the MT/span shift. No raw-pair difference is
  hidden in an aggregate.

### B-FP32

- `GEN-0023`: same MT difference.
- `GEN-0069`: same MT/span shift.
- Raw pair arrays differ on 1/104 case (`GEN-0069`, attributable to the MT token
  sequence shift).

### Pairwise model behaviour

- A vs B-INT8: 35 cases differ; 11 also differ in abstention.
- B-INT8 vs B-FP32: only `GEN-0019` differs. B-INT8 is `OK`/`Western`; B-FP32
  is `ABSTAIN`/`NO_ALIGNED_TARGET_TOKEN`. This matches the accepted desktop
  references for B and C and is not an Android defect.
- A vs B-FP32: 36 cases differ; 12 also differ in abstention.

Full per-case rows are in `per-case.json`; individual difference details are in
`differences.md`.

## 6. Unicode, offsets, punctuation and MWE

- Source text, tap and U-LONGEST selection matched the accepted fixture
  104/104 for every configuration; UTF-16 offsets were preserved.
- `SYN-002` (emoji) and `SYN-003` (NFD combining `niño`) are `OK` in A, B and C
  with `house`/`child` target spans.
- 24/104 cases selected an expression longer than the tap (`EXPRESSION_SELECTED`);
  2 were `AMBIGUOUS`; 78 `TAP_ONLY`; these counts are identical across A/B/C.
- Punctuation is present in all 104 fixtures and is tokenized/selected without
  crashes.
- Max observed BPE total was 100 tokens (`GEN-0079`), well below the 512 guard.

## 7. Automated tests

- Accepted analysis Python tests:
  - lexical-candidate-runner: **35 tests OK**.
  - aligner-compact: **14 tests OK**.
  - mwe-source: **15 tests OK**.
- JVM tokenizer/offset harness: **441/441 lines identical** to the accepted
  Python tokenizer; 0 differences.
- `./gradlew :app:testDebugUnitTest`: BUILD SUCCESSFUL; the diagnostic module has
  no JVM test sources.
- No Android instrumentation test sources existed; the in-app automated parity
  harness is the Android automated test used here (104 cases x 3 configurations).
- Native arm64 probe: 104/104 translation and token arrays identical to the
  Android app's A pipeline; A extraction identical on 104/104 (the two desktop
  differences above are platform-vs-reference, not app-vs-probe).

## 8. Discovered defect (not fixed)

**VERIFY-HARNESS-NPE-01** — the parity harness throws a `NullPointerException`
when a malformed/empty case aborts `Pipeline.process` before Candidate B is
initialized. `Pipeline.process` itself returns `ERROR` with
`IllegalArgumentException: tap overlaps no source token`; the app does not crash.
The 106-case B-INT8 verification run aborted at `NEG-EMPTY` because
`MainActivity` read `decided.pairs` on a null candidate. This is a test-harness
defect, not a demonstrated production-path defect, and it is reported here
without a silent fix.

Other malformed input: `NEG-LONG` (600 repeated words) on A produced a very long
but non-empty `OK` translation; B/C did not reach it because the harness aborted
at `NEG-EMPTY`. The diagnostic UI exposes only frozen fixtures/reading text, not
free-form input.

## 9. Limitations

- Emulator results are not physical-device measurements.
- 104 cases are development/synthetic; this is not independent linguistic
  evaluation, not a blind holdout and not correctness proof.
- Raw alignment matrices are numeric platform evidence; exact float equality
  with the macOS desktop build is not expected.
- No Android instrumentation test sources exist.
- The malformed-input harness defect above remains open for review.
- The owner-reported APK and the verification APK are different artifacts; the
  owner acceptance is not used as functional evidence.

## 10. Handoff contents

Recommended archive:
`ANDROID-FEASIBILITY-01-FUNCTIONAL-VERIFICATION.zip` (local-only).

It contains `run.json`, `summary.json`, `comparison.json`, `comparison-table.md`,
`differences.md`, `per-case.json`, `android-predictions-104.jsonl`,
`desktop-reference-104.json`, raw desktop references, `native-probe-104.jsonl`,
negative-test evidence, automated test logs and `SHA256SUMS`.

Stop after this functional-verification handoff. The technical lead reviews the
implementation and results before authorizing any final linguistic evaluation.
No performance testing is added.
