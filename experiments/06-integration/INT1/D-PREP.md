# INT1 — D preparation (not a D claim)

**Status:** superseded by [D-BUILD.md](D-BUILD.md) for the English-only internal
APK. D acceptance has **not** been performed. The physical `vino` and
alternative-overload findings are addressed by the 0.3.0 contextual fix; see
[FIX-RESULT.md](FIX-RESULT.md). Ordinary-text coverage/runtime is in
[D-BUILD.md](D-BUILD.md#5-ordinary-text-coverageruntime).

## Candidate APK (internal only)

- Handoff: `ReaderHuider/artifacts/INT1/reader-huider-en-0.3.0-int1-dprep.apk`
- Build output: `experiments/06-integration/INT0/app/build/outputs/apk/debug/app-debug.apk`
- SHA-256: `5c1c65fc2b4abe2483d5c35835157f938a82ef9d3e1e0d31dc9714b19159161b`
- Size: **23,806,817 bytes**
- versionCode / versionName: `3` / `0.3.0-int1`
- Packaged language assets:
  - `assets/int1-english-pack.tsv` — 14,508,036 bytes
  - `assets/int1-english-expressions.tsv` — 1,360,276 bytes
  - no Russian asset is packaged; the Russian TSV is preserved in
    `INT1/archive/russian/` and ignored by Git.
- This is a debug APK containing internal, licence-unresolved data. It is not a
  distribution candidate and must not be published.

## Current D blockers

1. **Manual S25 Plus run pending.** No ADB/USB connection is required; the
   owner installs the APK manually. The C smoke is an emulator run and is not a
   physical validation.
2. **Ordinary-text coverage done.** `05_lectura_cotidiana_a2b1_utf8.txt`:
   875/895 forms covered; runtime 635 Resolved / 240 Ambiguous / 20 Missing /
   0 Error. 17/20 missing forms have a pack lemma (form-linkage gap), 3 have no
   lemma. Resolved is not a correctness claim.
3. **V3 update compatibility verified on emulator.** Same package/signature,
   versionCode 1→2→3; documents/lookup_events/reading_progress all survived
   `adb install -r`. Do not uninstall the owner's app.
4. **Licence/provenance unresolved.** The pack is a derivative of PoC 02
   variant A. Distribution, Play/APK sharing and derived-data publication remain
   blocked.
5. **Packaging decision pending.** The English-only APK is built; the final
   TSV-vs-SQLite decision still depends on ordinary-text/device measurements.
6. **Old holdout is diagnostic.** `holdout-en.tsv` informed two general
   expression-index fixes. The new `holdout-en-2.tsv` was run once after the
   rules were frozen: 27 correct, 0 wrong, 3 ambiguous. Do not tune on it.

## D checklist (when approved/unblocked)

- [x] Build an English-only debug candidate without the Russian asset.
- [x] Record APK SHA-256, size, assets and signature.
- [x] Run `research/coverage.py` and `OrdinaryTextAuditTest` on the owner
      ordinary-text set; results in D-BUILD.
- [ ] Install on the physical S25 Plus; verify import, card, history, highlight,
      airplane mode, popover dismissal and no ANR.
- [x] Verify V3 signature compatibility and User DB update preservation on the
      emulator (documents/events/progress unchanged).
- [x] Run `holdout-en-2.tsv` once; do not change rules afterwards.
- [ ] Record licence/provenance decision before any distribution.
- [ ] Do not push/merge without explicit owner permission.

## Commands used

```bash
adb devices -l
shasum -a 256 app/build/outputs/apk/debug/app-debug.apk
unzip -l app/build/outputs/apk/debug/app-debug.apk | grep assets/
python3 research/coverage.py \
  --pack core/src/main/assets/int1-english-pack.tsv \
  --expressions core/src/main/assets/int1-english-expressions.tsv \
  --text <ordinary-text.txt>
```
