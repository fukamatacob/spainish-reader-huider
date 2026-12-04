# REPORT — ALPHA-READING-MODES-01-CLOSEOUT

Issue: [#14](https://github.com/fukamatacob/spainish-reader-huider/issues/14).
Status: **READY_FOR_REVIEW — stopped for the technical lead.**

Base for the closeout: `b6206f45e4fc962db3316f8822452f3bed7cd58a`.
Result: `22d1b574a98ad0de69c38ae0e135f1e09cf03eac` / tree `7a16f736e7930a1f644f65bc3cb3d147ebc7d3ce`.

Only the two review findings were changed: three files, +150/−3. The mapping
(`ReadingMode.kt`), the Reader UI (`ReaderScreen.kt`), `AppViewModel`, `App`,
`core/`, `schemas/`, `tools/` and `docs/` show an empty diff.

## R01 — safe read of a wrongly typed preference

`readEnum` used `SharedPreferences.getString`, which throws `ClassCastException`
when the key holds a value of another type; a wrong-typed entry could therefore
abort `AppViewModel` initialization instead of falling back. The value is now read
through `preferences.all[key] as? String`, so an absent, malformed or wrongly
typed entry falls back per key while the correctly typed second value is still
read.

Regression: `ReadingPreferencesStoreTest#aWrongTypeEntryFallsBackWithoutDiscardingTheValidValue`
covers a non-string mode (`putInt`) with a valid intensity, and the mirrored case
(valid mode, boolean intensity).

## R02 — a hidden marking still accumulates, and Learning reveals the current level

This was an evidence gap, not a defect. `EncounterReaderTest` gains one scenario
that reuses its accepted synthetic fixture, injected monotonic clock and real
gesture helpers — no policy is re-implemented and the full decay progression is
not repeated:

- the unit starts at count 0 and HIGH, and Reading paints no amber;
- a real qualified visit (dwell + real gesture, the accepted cadence) commits
  count 1 and MID while the marking is hidden;
- the epoch is unchanged, so the display mode did not reset the cycle;
- switching back to Learning/Normal paints the CURRENT MID and no HIGH, adds no
  encounter and resets no epoch.

## Verification

Only the two directly affected scenarios were run on `handoff-alpha` (API 36):

```text
ReadingPreferencesStoreTest#aWrongTypeEntryFallsBackWithoutDiscardingTheValidValue → OK (1 test)
EncounterReaderTest#aHiddenMarkingStillAccumulatesAnEncounterAndLearningRevealsTheCurrentLevel → OK (1 test)
```

Original XML and raw instrumentation output are in this directory; the closeout
diff against the base is `closeout-diff.patch`. No checkpoint package, APK, new
archive or additional screenshot was produced, and previously accepted evidence
was not re-uploaded.

## Limitations

Emulator API 36 only; no physical device is needed for this closeout. No full
regression suite was run, per TASK.
