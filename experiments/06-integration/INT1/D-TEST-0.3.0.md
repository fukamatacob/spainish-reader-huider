# INT1 0.3.0 — manual S25 Plus D-test

**Status:** **DEVICE TESTED — PARTIAL** on Samsung Galaxy S25 Plus
(owner report, 2026-11-29). INT1 is **not** closed as Engineering Validation
Complete. The P1/P2 fixes and the next internal build are in
[D-TEST-0.3.1.md](D-TEST-0.3.1.md); this file remains the 0.3.0 record.
**APK:** `ReaderHuider/artifacts/INT1/reader-huider-en-0.3.0-int1-dprep.apk`
**SHA-256:** `5c1c65fc2b4abe2483d5c35835157f938a82ef9d3e1e0d31dc9714b19159161b`
**versionCode / versionName:** `3` / `0.3.0-int1`

Install **over** 0.2.0 (do not uninstall); same debug signature, versionCode 3.
The physical report confirms installation/update behavior; History content is
still affected by the P1 contract failure below.

## Reported result

### Confirmed

- `Mateo vino después de desayunar.` → local `venir / VERB / to come`.
- `mujer`, `música`, `parque`, `juntos` in the checked sentences → expected
  main values.
- popover, Word Card and reading-position restore work.

### Failed / partial

- **P1 History:** repeated
  `History write failed: resolved result must have one candidate` on successful
  Resolved results.
- **P1 highlight:** inconsistent highlighting across viewed words.
- **P2 dictionary fallback:** `videos` is Missing; the card shows the outdated
  CC0-fixture message although the English pack is active.
- **P2 offline DeepSeek:** `Talking to DeepSeek…` → `Cannot reach DeepSeek`;
  physical logcat/preflight state is not yet available.
- Not separately confirmed in the owner report: `Bebimos vino tinto`,
  `Su mujer…`, `La música escribió…`, History content, highlight, and the exact
  offline no-network path.

Detailed root causes and the minimal fix plan:
[RCA-DTEST-0.3.0.md](RCA-DTEST-0.3.0.md).

## INT1 closure criterion (owner/D-test)

The physical report is PARTIAL, so this criterion is **not met yet**. After the
P1/P2 fixes and a new physical report:

- if 0.3.0 correctly distinguishes **both** `vino` uses, selects the expected
  values for the other tested words, and does not break Reader functions
  (popover, History, highlight, position), close INT1 as
  **Engineering Validation Complete**;
- this is **not** a confirmation of general language quality and **not Alpha**;
- remaining value-selection errors are documented as inputs to PoC 07;
- application regressions (Reader/card/history/etc.) stay in INT1 and are fixed
  there, not deferred to the research benchmark.

The D-test remains the owner’s manual report; no automated run can substitute
for the physical result.

## Five checks

1. **vino**
   - `Mateo vino después de desayunar.` → local main `venir / VERB / to come`.
   - `Bebimos vino tinto.` → local main `vino / NOUN / wine`.
   - Check that `More` still contains the other reading.
2. **mujer**
   - `Una mujer habló.` → `woman`.
   - `Su mujer llegó temprano.` → `wife`.
3. **música / familia / parque / juntos**
   - `Escuchamos música en el coche.` → main `music`; `song` in More.
   - `La música escribió una partitura.` → `músico / musician` where the source
     relation applies (not a generated “female” gloss).
   - `El tiempo y la familia.` → main `family`; relative/relation in More.
   - `En el parque había niños.` → main `park`; parking/ammo not equal main.
   - `Decidieron continuar el paseo juntos.` → `together`.
4. **Reader regression**
   - popover outside tap / Back / X;
   - History and highlight;
   - reading position survives reopening;
   - no ANR.
5. **Offline DeepSeek**
   - airplane mode **and Wi-Fi off**;
   - press Clarify: immediate explicit offline error, no “Talking to DeepSeek…”,
     no HTTP/response.
   - If Wi-Fi is still connected, the device is legitimately online and a request
     may be sent; that is not the offline scenario.

## Evaluation caveats

- Ordinary-text `Resolved` 596 → 635 is a runtime outcome, not semantic
  accuracy. There is no independent review of those 635 translations.
- The contextual selector is confirmed on the limited required/natural sets,
  not on arbitrary text.
- `parque de bomberos` = fire station and `parque de artillería` = artillery
  depot are MWEs; returning Ambiguous is not a fully correct translation. They
  are queued for the future MWE set, not a 0.3.0 blocker.
- Do not distribute this internal, licence-unresolved build.
