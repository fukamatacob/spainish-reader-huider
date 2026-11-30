# ANDROID-FEASIBILITY-01 — diagnostic APK

Status: functional-verification handoff, independent review required. Performance benchmarking was cancelled; owner practical-performance acceptance is recorded separately.

Functional verification: `handoff/functional-verification-01/`.

This directory contains the source of a standalone, offline diagnostic APK. It
is **not** production Reader Huider and does not change the production app.

## Identity

| Field | Value |
|---|---|
| Application ID | `net.awkay.spanishreader.diagnostic` |
| Version | `0.1.0-android-feasibility-01` |
| Baseline HEAD | `1f865ef2ce824f31abf2c929e941ced1cc32a3cd` |
| Bergamot upstream | `9271618ebbdc5d21ac4dc4df9e72beb7ce644774` |
| APK SHA-256 | `e6dba1f79c781d71f2b357dcdec0de0f80b3d0b89a42a1300781cc0ac7f8f45e` |
| APK bytes | `1,009,151,812` |
| Local APK | `artifacts/ANDROID-FEASIBILITY-01/reader-huider-android-diagnostic-0.1.0-android-feasibility-01.apk` |

The APK is deliberately large because it contains both accepted SimAlign ONNX
models (INT8 and FP32) plus the Bergamot model. It is not published.

## Configurations

- **A** — Bergamot Native + U-LONGEST.
- **B-INT8** — Bergamot + U-LONGEST + accepted 8-layer SimAlign ONNX INT8 ArgMax
  (`41c0e6ff…`).
- **B-FP32** — same pipeline with accepted FP32 control (`21dac1f6…`).

Only one configuration is loaded at a time. No result cache or prefetch is used.

## Build environment

- JDK 21.0.13.1 (Temurin), `main/.cache/tools/jdk21`.
- Android SDK build-tools `36.0.0`, platform `android-37.0`.
- NDK `28.2.13676358` (r28c).
- CMake `3.31.6` from the Android SDK.
- Gradle wrapper `9.8.0`, Android Gradle Plugin `9.4.1`.
- ONNX Runtime Android `1.22.0`.
- Emulator: ARM64 API 36 (`emulator-5554`).

The SDK `cmdline-tools/latest` was previously incomplete and `sdkmanager`
failed with `ClassNotFoundException`. It was repaired by replacing only
`cmdline-tools/latest` with the official command-line tools archive; the rest of
the SDK was not replaced.

## Native build

`native/build_android.sh` clones the pinned upstream revision, initializes
submodules, applies the recorded patches, and builds `libbergamot_android.so`
and the diagnostic probe. The accepted source checkout is not modified.

Recorded patch stack:

1. add probe target (accepted desktop patch),
2. Marian build compatibility (accepted desktop patch),
3. SentencePiece build compatibility (accepted desktop patch),
4. skip non-Android executables,
5. Android call-stack compatibility.

`native/build-info.txt` records flags, submodule revisions, library hashes and
page-size evidence. The JNI library in the APK is 16 KB-page aligned.

## Local assets

The following are local-only and ignored by Git because of unresolved
licenses/provenance or size:

- `app/src/main/assets/models/bergamot/` — accepted model, vocab, shortlist.
- `app/src/main/assets/models/simalign/` — accepted INT8/FP32 ONNX models,
  tokenizer files.
- `app/src/main/assets/inventory/u_inventory.txt` — compact projection of the
  accepted U inventory (one normalized token sequence per line).
- `app/src/main/assets/cases/parity.json` — 4 synthetic + 13 development parity
  inputs and expected A/B-INT8/B-FP32 outputs.
- `app/src/main/assets/cases/warm30.json` — 30 frozen development cases.

`cases/reading.txt` is original synthetic Spanish text written for this
diagnostic and is committed.

To build locally, provision those paths from the accepted worktrees described in
`handoff/ANDROID-FEASIBILITY-01-HANDOFF.md`, then:

```bash
export JAVA_HOME=.../jdk21/Contents/Home
export ANDROID_HOME=.../android-sdk
export GRADLE_USER_HOME=.../main/.cache/gradle
./gradlew :app:assembleDebug
```

## Protocol

- Cold: three separate process sessions per configuration, each with one model
  initialization and one first tap. Activity recreation is not a cold run.
  After saving, the app offers a process restart; Android force-stop is the
  fallback. Timings are process-cold, not filesystem-cold.
- Warm: 30 frozen cases, models resident, deterministic taps, no cache.
- Reading: 10 minutes, fixed Spanish text, ordinary taps while inference runs,
  monotonic timings, frame timing/jank, PSS, `VmHWM`, thermal and battery
  indicators. Unavailable metrics are emitted as unavailable/-1.

The emulator results are **not** physical-device results.

## Files

- `app/` — Android project.
- `native/` — JNI bridge, CMake, patches, build script.
- `reference/` — local-only generation scripts and reference vectors.
- `handoff/` — first-handoff report, export example and checksums.
