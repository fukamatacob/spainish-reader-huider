# ANDROID-FEASIBILITY-01 — first handoff

**Status:** historical performance/handoff evidence. Performance benchmarking was
cancelled on 2026-12-01; owner practical-performance acceptance is separate.
Functional verification is in
`handoff/functional-verification-01/FUNCTIONAL-VERIFICATION-01-HANDOFF.md`.

**Date:** 2026-11-30

## 1. Baseline and source commit

| Field | Value |
|---|---|
| Baseline HEAD | `1f865ef2ce824f31abf2c929e941ced1cc32a3cd` |
| Baseline tree | `650907361f9c7087a57546fd5794f86f73da46e6` |
| Branch | `research/android-feasibility-01` |
| Worktree | `worktrees/android-feasibility-01` |
| Source/build commit | `267b41ad535ae003198f119892aed2a9eb9c965a` |
| Source/build tree | `01301f9086679a5ac412ac6d5c056587e891784c` |
| Parent of source/build commit | `6464aa9e1c64f67fd458ee072d00fafe6e73756a` |
| Diff | 46 new files under `experiments/06-integration/ANDROID-FEASIBILITY-01/`; 1 documentation file changed (`docs/PROJECT_STATE.md`); no production code changed |

The APK was built from `267b41a`. Later commits in this branch add handoff
documentation and do not change app/native code or the APK.

## 2. Native provenance

- Bergamot upstream: `9271618ebbdc5d21ac4dc4df9e72beb7ce644774`.
- Submodules are pinned to the accepted revisions; full list in
  `native/build-info.txt`.
- NDK `28.2.13676358` (r28c), CMake `3.31.6`, arm64-v8a, Android API 28,
  `c++_shared`, Release.
- Patches: the three accepted desktop build patches plus two Android
  compatibility patches (skip non-Android executables; avoid unavailable
  `backtrace`). Patch files and the reproducible build script are in `native/`.
- Pre-strip `libbergamot_android.so`:
  `88fc78a4c8afed0e839da63e9635095dc4be66ba0679fa2525af64d5590390d8`.
- APK-stripped `lib/arm64-v8a/libbergamot_android.so`:
  `ccd6def474fd245f1dbf5b32f1eda00c4613071ecb47d11392c70e061f2da8c6`.
- 16 KB page-size compatibility verified: all `LOAD` segments align `0x4000`.
- Loader dependencies: `liblog`, `libandroid`, `libdl`, `libm`,
  `libc++_shared`, `libc`.

Environment note: the existing SDK `cmdline-tools/latest` was incomplete and
`sdkmanager` failed with `ClassNotFoundException`. It was repaired by replacing
only that directory with the official command-line tools; the rest of the SDK
was not replaced. NDK/CMake were installed and pinned.

## 3. APK and export example

| Artifact | Path | SHA-256 |
|---|---|---|
| APK | `artifacts/ANDROID-FEASIBILITY-01/reader-huider-android-diagnostic-0.1.0-android-feasibility-01.apk` | `e6dba1f79c781d71f2b357dcdec0de0f80b3d0b89a42a1300781cc0ac7f8f45e` |
| Emulator export | `experiments/06-integration/ANDROID-FEASIBILITY-01/handoff/ANDROID-FEASIBILITY-01-EMULATOR-EXPORT.zip` | `68d58f933c6ba83c03552427ebcd9941dfd7a77f3376d0a9c9bdb1869bfffe8a` |

APK: `net.awkay.spanishreader.diagnostic`, version `0.1.0-android-feasibility-01`,
1,009,151,812 bytes. Debug-signed; installable as a private diagnostics app.
The APK embeds both accepted SimAlign ONNX models, hence its size.

The export ZIP contains exactly:

```text
run.json
measurements.csv
results.jsonl
diagnostics.json
summary.json
```

Emulator export observed: 36 process sessions, 300 measurement rows, 51/51
functional parity cases, 150 reading taps, 0 reading errors, 3 frame-stat
sessions. The export is local-only and is not published.

## 4. Configurations

- **A** — Bergamot Native + U-LONGEST.
- **B-INT8** — Bergamot + U-LONGEST + accepted SimAlign 8-layer ONNX INT8 ArgMax.
- **B-FP32** — same pipeline with accepted FP32 control.

Accepted model identities are unchanged:

- INT8 `41c0e6ffd8386b746c900a971f04b172b64b922e503e6bfaf19d0a35ebc2594c`.
- FP32 `21dac1f68fb5792c6767c9dbefe0a8443680b53451c61fa5e5b1c2241a3453f7`.
- Bergamot model/vocab/shortlist hashes are in `run.json` and `native/build-info.txt`.

Only one configuration is loaded at a time.

## 5. Emulator verification

Environment: `emulator-5554`, `sdk_gphone64_arm64`, Android 16 / API 36,
arm64-v8a, offline. These are **emulator** results, not physical S25 Plus
results.

### Cold protocol

Three separate process sessions per configuration, each with its own PID and
process-session ID, persisted results, one initialization and one first tap.
No Activity recreation was counted. After each cold run the app offered
self-restart; force-stop was used as the fallback for the next session.

| Config | init ms (3 sessions) | first tap ms | native model load ms | ONNX init ms |
|---|---|---:|---:|---:|
| A | 937, 536, 505 | 179, 233, 201 | 79.904, 295.436, 156.519 | 0 |
| B-INT8 | 4484, 2407, 1609 | 306, 189, 197 | 203.542, 320.521, 317.684 | 4058, 1705, 913 |
| B-FP32 | 5351, 2622, 1781 | 268, 225, 218 | 213.764, 371.678, 160.274 | 4890, 1753, 1183 |

First-session times include local asset extraction; later sessions reuse the
installed files. These are process-cold, not filesystem-cold. The first tap is
recorded as `cold_first_tap`; no launcher-to-first-frame latency is claimed.

### Warm benchmark

30 frozen development cases per configuration, models resident, deterministic
UI-equivalent taps, no cache/prefetch. p50/p95 use nearest-rank.

| Config | n | min | p50 | p95 | max | mean |
|---|---:|---:|---:|---:|---:|---:|
| A | 30 | 17 | 49 | 103 | 111 | 54.7 |
| B-INT8 | 30 | 54 | 83 | 251 | 308 | 108.1 |
| B-FP32 | 30 | 84 | 135 | 277 | 449 | 160.9 |

### Reading session

Same fixed Spanish text for every configuration; ten minutes; taps while
inference runs; scrolling; monotonic timings; PSS/`VmHWM`; frame/jank; thermal
and battery indicators.

| Config | taps | errors | duration | tap p50 / p95 ms | frames | jank >16.67 ms |
|---|---:|---:|---:|---:|---:|---:|
| A | 46 | 0 | 600,199 ms | 52 / 80 | 35,588 | 301 |
| B-INT8 | 52 | 0 | 600,310 ms | 122 / 162 | 35,639 | 265 |
| B-FP32 | 52 | 0 | 600,337 ms | 177 / 271 | 35,636 | 290 |

Observed emulator diagnostics (not physical-device values):

- max PSS 1,152,292 KB; max sampled `VmHWM` 1,272,540 KB;
- thermal status 0; battery ~25 °C, 100%, charging;
- installed sizes: APK 1,009,151,812 B; Bergamot model 31,561,787 B;
  Bergamot vocab 816,054 B; shortlist 4,636,248 B; FP32 ONNX 595,820,435 B;
  inventory 1,611,747 B.

### Parity

The APK self-test compares 4 synthetic + 13 development cases against frozen
desktop references: source selection, MT, status, target span, primary
translation and abstention reason; raw word-pair arrays are also recorded.

- A: **17/17 functional**; native extraction also 17/17 in a separate arm64
  probe. Android vs desktop soft-alignment values differ numerically on five
  cases, but translation, token arrays and A extraction are identical on all 17.
- B-INT8: **17/17 functional**; raw word-pair arrays matched 16/17.
- B-FP32: **17/17 functional**; raw word-pair arrays matched 17/17.
- Overall: **51/51 functional parity**.

The single B-INT8 raw-pair difference (`GEN-0097`) does not change status,
selected span or primary translation. It is recorded as platform numeric
variation, not a functional mismatch. Evidence:
`handoff/native-probe-parity.json` and `results.jsonl` in the export.

Other emulator checks: install, offline operation, UI responsiveness during
inference, export through `ACTION_CREATE_DOCUMENT`, and persisted results across
process restarts.

## 6. Scope and restrictions observed

- No production Reader Huider integration, no production APK overwrite.
- No model weights, tokenizer, extraction algorithm, quantization, tuning or
  GPU/NPU changes.
- No result cache or prefetch.
- No blind/gold access, no public APK/model publication.
- No USB/ADB connection to the owner's phone; physical testing is owner-run
  through the APK UI only.
- Emulator measurements are explicitly labelled as emulator results.

## 7. Owner installation and test instructions (after independent review)

1. Transfer
   `artifacts/ANDROID-FEASIBILITY-01/reader-huider-android-diagnostic-0.1.0-android-feasibility-01.apk`
   to the Galaxy S25 Plus by file transfer. Do not use USB debugging/ADB.
2. Allow installation from the file manager for this one APK, verify the
   SHA-256 above, and install. The app ID is distinct from production Reader
   Huider.
3. Open **Reader Huider Diagnostics**. Select A, B-INT8 or B-FP32.
4. For each configuration, run the cold session three times. After each cold
   session use **Restart app process**; if the system blocks self-termination,
   force-stop the app from Android settings, then reopen. Do not count Activity
   recreation as a cold run.
5. Run the automatic 30-case warm benchmark and the 17-case device
   smoke/parity self-test for that configuration.
6. Start the ten-minute reading session; scroll and tap words normally. Repeat
   for each configuration.
7. Tap **Export diagnostic ZIP**, save it, and return that one archive plus a
   brief subjective UX note. Screenshots are optional.
8. The APK needs no network, root or developer options.

## 8. Review gate

Stop here. Independent review of this diagnostic build is required before the
owner performs physical testing. The technical lead independently evaluates each
configuration as FEASIBLE / FEASIBLE WITH OPTIMIZATION / NOT FEASIBLE / BLOCKED
from the owner-exported results. No production integration is authorized.
