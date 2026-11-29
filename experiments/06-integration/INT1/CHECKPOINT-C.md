# INT1 — checkpoint C status

> **Language-direction note (SPEC v0.22):** the Russian-primary experiment is
> withdrawn from INT1. The product requirement is Spanish → English. This file
> is preserved as historical INT1 work until the English B2 plan replaces it.

**Status:** **PARTIAL — technical V3 defects fixed; provisional Russian pack is
wired into the app for an internal prototype.** This is still not a user-facing
accepted dictionary and not an owner build.

## 1. Popover / Word Card

Implemented:

- outside tap on the Reader background/blank paragraph closes the card and
  clears focus;
- Back with an open card dismisses it without leaving the Reader;
- X and outside tap close the full Word card;
- tapping another word replaces the lookup session and ignores the old response;
- inside the full card consumes taps so it does not close accidentally.

Evidence:

- `IntegrationFlowTest`: outside quick popover, Back quick popover, X full card,
  outside full card, Back full card — PASS;
- `ReaderControllerTest`: `dismissSelectionClearsCardAndFocus`,
  `tappingAnotherWordReplacesTheCurrentLookup` — PASS.

This addresses the V3 outside-tap regression after `LazyColumn`. Pixel/card
geometry remains untested on S25.

## 2. Offline DeepSeek

Implemented:

- network snapshot with transport/validated diagnostics;
- no validated internet → `No internet connection. Connect and retry.`;
- validated network but DNS/server/route failure → `Cannot reach DeepSeek.
  Check your internet connection and retry.`;
- technical detail such as `host resolution failed` is log-only;
- failure-time network recheck collapses a lost connection to the no-internet
  message;
- local card remains independent.

Tests:

- `LlmErrorPresenterTest` — 5 tests;
- `OfflinePolicyTest` — 5 tests, including network lost during request and
  reachable-network classification.

The exact V3 preflight miss is not claimed as proven; the behavior is covered by
the state classification and unit tests. No live request was made.

## 3. Evidence

Commands:

```sh
./gradlew --offline --no-daemon :app:testDebugUnitTest
./gradlew --offline --no-daemon :app:connectedDebugAndroidTest
```

- app JVM: **16/16 PASS**
- app Android/instrumentation: **18/18 PASS**
- core JVM: **27/27 PASS** (including 14 Language Core tests)
- XML: `results/app-tests/`, `results/core-tests/`

## 4. Language Core integration (C2 first slice)

- `ReaderController` accepts an optional `LanguageCore`; the app loads
  `int1-provisional-pack.tsv` from assets when present.
- `DelimitedLanguagePack` + `LocalLanguageCore` are now used for the normal token
  lookup; the INT0 fixture remains the fallback when the provisional asset is
  absent.
- The card displays the Russian primary value and trusts the existing
  `LookupUi`/User DB path; `ventana` resolves to `окно` on the emulator, and the
  successful lookup appears in History.
- Outside-tap closing of the resulting card works; screenshots:
  `results/screenshots/01-ventana-russian-card.png`,
  `02-outside-tap-closed.png`, `03-ventana-history.png`.

This is a **prototype slice**, not full C2:

- the card does not yet show the dictionary lemma + grammar separately from a
  contextual form;
- no minimal learning highlight projection;
- no User DB source/meaning migration (current event records store the pack
  version, not per-meaning source provenance);
- no expression data loaded into the app;
- no ARM64 performance measurement with the pack;
- no owner APK.

## 5. Not done yet

- Full contextual-vs-dictionary card presentation.
- Learning highlight.
- Additive User DB meaning/source schema + upgrade test.
- Expression index data and regional mapping.
- D corpus + holdout quality metrics (candidate recall, auto-selection, Wrong,
  Ambiguous, Missing, Russian quality).
- One owner APK and S25 physical test.

## 6. Next C2

1. Add contextual-vs-dictionary display and grammar line; no generated forms.
2. Add minimal committed-event highlight.
3. Add the additive User DB meaning/source schema and upgrade test.
4. Load expression/regional data or show explicit `Missing/Ambiguous`.
5. Measure lookup/scroll on ARM64; then prepare one owner build in D.

D metrics: candidate recall, auto-selection, Wrong, Ambiguous, Missing, Russian
quality, separately for corpus and holdout. Synthetic-pack unit tests are not a
quality claim.
