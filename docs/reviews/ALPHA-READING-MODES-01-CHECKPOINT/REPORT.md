# REPORT — ALPHA-READING-MODES-01

Issue: [#14 AUD-READING-MODES](https://github.com/fukamatacob/spainish-reader-huider/issues/14).
Parent: AUD-READING-MODES. Normative: SPEC §8.5, AUD-UX16-L721.

Status: **READY_FOR_REVIEW — stopped for technical-lead independent review.**

## 1. Revision and environment

| Field | Value |
|---|---|
| Base | `1cbd6e498753fa87a9b079447dfc54f81579b271` / tree `97d6c48aba24b9fd081c9a7ff42007fbc08e5894` |
| Result | `b6206f45e4fc962db3316f8822452f3bed7cd58a` / tree `b3879b8036c04aeeb77a82480ba04dd8ab23c2f3` |
| Branch | `development/alpha-reading-modes-01` |
| Worktree | `ReaderHuider/worktrees/alpha-reading-modes-01` |
| AVD | `handoff-alpha`, API 36, `emulator-5566`, ADB 15372 |
| JDK / SDK / Gradle | Temurin 21 / compileSdk 37 / 9.8.0 offline |

Prerequisites verified before start: #11 `CLOSED`, #13 `CLOSED`, #14 `OPEN` with
`workflow:in-progress`. `git status --short --branch` was clean; `HEAD` and tree
matched the assigned base exactly.

Scope respected: `core/`, `schemas/`, `TerraBentoTheme.kt`, `tools/`, `docs/`
and `SPEC.md` show an empty diff. No User DB schema or migration change.

## 2. What was implemented

### 2.1 Preference (two explicit enums, app-private)

`ReadingMode { READING, LEARNING }` and `MarkingIntensity { NORMAL, SUBTLE, OFF }`
in `ReadingMode.kt`. Defaults are Learning + Normal, exactly today's appearance.

`ReadingPreferencesStore` keeps only these two values in one small app-private
`SharedPreferences` file (`reader-display-preferences`). Missing, unrecognised or
corrupted entries fall back to the defaults instead of throwing; the two values are
read independently, so a corrupted intensity does not discard a valid mode.

### 2.2 Single source of state

`AppContainer` owns the store; `AppViewModel` loads it once and is the only holder
of the current `ReadingPreferences`, with `setReadingMode` / `setMarkingIntensity`
persisting on selection. `App.kt` passes the value and callbacks into
`ReaderScreen`, so there is no per-document mode and no competing `remember`.

`ReadingPreferences` is annotated `@Immutable`. Without it, the allocating default
on an unstable parameter caused infinite recomposition in the existing Reader
tests; with it, the previously passing suites are green again.

### 2.3 Render mapping (display only)

One pure function, `effectiveMarkingIntensity(mode, intensity, level)`, applied at
the amber draw step only:

| Mode | Intensity | HIGH | MID | LOW | NONE |
|---|---|---|---|---|---|
| Reading | any | NONE | NONE | NONE | NONE |
| Learning | Normal | HIGH | MID | LOW | NONE |
| Learning | Subtle | MID | LOW | NONE | NONE |
| Learning | Off | NONE | NONE | NONE | NONE |

No alpha blending and no new colour: the result is one of the approved tokens or no
paint. `controller.highlights` is not filtered; candidates, qualification, epochs,
status, acknowledgement, history, network, geometry, focus and layout are untouched.

### 2.4 Menu

Compact Reading/Learning and Normal/Subtle/Off buttons in the existing Aa dropdown:
Terra Bento colours, 48 dp targets, selected state announced through standard
`selected` semantics, intensity disabled while Reading hides the result but retained.
Existing typography controls and menu interruption semantics are unchanged.

## 3. Acceptance evidence

### 3.1 Pure JVM mapping — exhaustive

`ReadingModeMappingTest`, 7 tests: every mode × intensity × level combination
(24 rows, asserted as a complete table), purity (no mutation of the argument),
and independent retention of intensity across a mode change.

### 3.2 Preference round-trip and fallback

`ReadingPreferencesStoreTest`, 5 tests: missing values default to Learning/Normal;
a saved preference round-trips through a fresh store instance; both values are
retained independently; unrecognised and partially corrupted entries fall back
per value without throwing.

### 3.3 Real Reader integration

`ReadingModeReaderTest`, 4 tests on the actual ReaderScreen with the real Aa menu:

- `switchingModesChangesOnlyThePaintedAmber` — a genuinely marked word is created
  through the real lookup path. Learning/Normal paints amber; Reading paints zero;
  returning to Learning reveals the current mark with the same token; Subtle leaves
  no HIGH and paints MID; Off paints zero. A full User DB snapshot (history size,
  highlight count, status, epoch, encounter count, vocabulary size) is identical
  before and after every toggle.
- `aLookupInReadingStillWritesHistoryAndShowsFocus` — in Reading a real tap still
  writes one history row and keeps the selection, while no persistent amber is
  painted.
- `pinnedWordIsHiddenInReadingAndShownInLearning` — a PINNED word is HIGH in
  Learning and hidden in Reading; the pin status is untouched.
- `preferencesSurviveReopeningTheReader` — stored Reading/Subtle is restored by a
  new controller, modelling restart/reopen.

### 3.4 Checkpoint

| Field | Value |
|---|---|
| RUN | `artifacts/android-handoff/20261204-134435-534578-checkpoint-b6206f45e4` |
| Task ID | `ALPHA-READING-MODES-01-checkpoint` |
| JVM selectors | 7 |
| Android selectors | 10 |
| XML | 17 tests, 0 failures/errors, 0 skipped |
| APK SHA-256 | `61ea2fecae5147f4568077b224d6d04041fece0c1baf3937a1216d675ac0604c` |

### 3.5 Renders (1080×2340, real composition)

| File | State | `#F3E7BC` | `#F6EDCF` | `#F8F2DE` |
|---|---|---:|---:|---:|
| `renders/learning-normal.png` | Learning / Normal | 9 949 | 0 | 0 |
| `renders/reading.png` | Reading | 0 | 0 | 0 |
| `renders/learning-off.png` | Learning / Off | 0 | 0 | 0 |

`reading.png` and `learning-off.png` are byte-identical, which is the expected
consequence of both mapping to no paint.

## 4. Verification commands

```text
$ git status --short --branch          # clean at start
$ git rev-parse HEAD 'HEAD^{tree}'     # base matched the assignment
$ ./gradlew :app:testDebugUnitTest :core:testDebugUnitTest
  → 261 tests, 0 failures
$ am instrument ReadingModeReaderTest        → OK (4 tests)
$ am instrument ReadingPreferencesStoreTest  → OK (5 tests)
$ am instrument TerraBentoReaderTest         → OK (7 tests)
$ am instrument LibrarySectionsTest          → OK (2 tests)
$ tools/android-handoff/handoff checkpoint … → READY_FOR_REVIEW
```

## 5. Limitations

- Emulator API 36 only; no physical device was used (not required for this
  implementation acceptance).
- Light theme only, which is the only theme in the MVP.
- Behaviour under a killed process was not exercised; process restart is modelled by
  a fresh store instance and a new Reader controller.
- No full regression suite was run, per TASK: only directly affected tests.

## 6. Evidence in this directory

```
plan.json                  checkpoint plan (selectors, emulator, base/tree)
result.json                CLI result, READY_FOR_REVIEW
source/product-diff.patch  complete product diff base→result
source/handoff-change.diff CLI-recorded change set
tests/jvm/1/…              original JUnit XML for the pure mapping suite
tests/android/1/…          original instrumentation XML per selector
renders/                   the three relevant mode renders
```
