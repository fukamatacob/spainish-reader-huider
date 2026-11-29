# INT1 — English-only internal APK (D-prep)

**Status:** 0.3.0 APK **DEVICE TESTED — PARTIAL** on the owner’s S25 Plus.
`vino`, `mujer`, `música`, `parque`, `juntos` and Reader basics are confirmed,
but History, highlight consistency, `videos` fallback and physical offline
DeepSeek remain open. See [RCA-DTEST-0.3.0.md](RCA-DTEST-0.3.0.md). This is
**not** a D acceptance and not a distributable build. The pack licences and
provenance remain unresolved.

## 1. Artifact

| Field | Value |
|---|---|
| Handoff path | `ReaderHuider/artifacts/INT1/reader-huider-en-0.3.0-int1-dprep.apk` |
| Build output | `experiments/06-integration/INT0/app/build/outputs/apk/debug/app-debug.apk` |
| SHA-256 | `5c1c65fc2b4abe2483d5c35835157f938a82ef9d3e1e0d31dc9714b19159161b` |
| Size | 23,806,817 bytes |
| Package | `net.awkay.spanishreader.integration` |
| versionCode / versionName | `3` / `0.3.0-int1` |
| Signer | Android Debug, certificate SHA-256 `d918f15699f0ac491cec1f67c222a1d34f05d05080760fa685eb49bf7f7f1cae` |
| minSdk / targetSdk | 26 / 36 |

Build command:

```sh
./gradlew --offline --no-daemon :app:assembleDebug
```

The English assets are deliberately **ignored by Git** (unresolved licences).
The handoff APK is therefore the artifact to install; a clean clone cannot
reproduce it without obtaining the external pack. Do not replace the prepared
APK with an APK built from a checkout where the English assets are absent.

## 2. APK content check

`unzip -l app-debug.apk`:

```text
assets/PublicSuffixDatabase.list          132,737
assets/int0-dictionary-v1.db               36,864   (CC0 English fixture)
assets/int1-english-expressions.tsv     1,360,276
assets/int1-english-pack.tsv           14,508,036
assets/schemas/1.sql                       13,703
```

- **No** `int1-provisional-pack.tsv` and no other Russian asset.
- The Russian asset was moved to
  [archive/russian/int1-provisional-pack.tsv](archive/russian/int1-provisional-pack.tsv)
  (ignored by Git, preserved locally, never packaged).
- `AppContainer` loads only `int1-english-pack.tsv` and
  `int1-english-expressions.tsv`. There is no Russian runtime branch or Russian
  UI string in `app`, `core`, `llm` or `secure` sources.
- The remaining `int0-dictionary-v1.db` is the CC0 English fixture used by the
  legacy fallback/tests, not a Russian pack.

## 2a. Physical D findings (DEVICE TESTED — PARTIAL)

Confirmed on S25 Plus:

- `Mateo vino después de desayunar.` resolves locally to
  `venir/VERB: to come`; DeepSeek was not involved.
- `mujer`, `música`, `parque`, `juntos` gave the expected main values in the
  checked sentences.
- popover, Word Card and position restore work.

Open after the physical test:

- History write fails with `resolved result must have one candidate`; the
  Resolved main+alternatives contract no longer matches the v1 User DB.
- Highlight is inconsistent because the failed History event means no committed
  highlight; see the RCA.
- `videos` is Missing and the card shows the outdated CC0-fixture message.
- Physical offline DeepSeek showed `Talking…` → `Cannot reach DeepSeek`; the
  physical preflight/HTTP log is still needed.
- Reader mechanics are not to be rewritten; these are data/contract/UX fixes.

Full RCA and minimal plan: [RCA-DTEST-0.3.0.md](RCA-DTEST-0.3.0.md).

These findings mean the C corpus metrics are not user-quality evidence.

## 3. Measurements (emulator `reader-poc01-s25`, Android 16)

These are emulator measurements, not physical S25 Plus results.

### Cold start

`adb shell am start -W` after `force-stop`, three runs:

| Run | TotalTime |
|---|---:|
| 1 | 1,626 ms |
| 2 | 1,568 ms |
| 3 | 1,527 ms |

### Pack load and lookup

Debug timing logs (`INT1Timing`), final APK:

| Event | Time |
|---|---:|
| Background `languageCore` parse (19,774 forms / 80,244 rows / 9,023 expressions) | **2.95–3.84 s** across runs |
| First card tap after background warm-up (`ventana`) | **11 ms** analyze |
| Warm lookup (`café`) | **1 ms** analyze |

Warm-up is started in `AppViewModel.init` on `Dispatchers.IO`, so the normal
first card tap does not pay the whole parse. Without it, the first tap could
wait for the full load.

### Memory after pack load + lookups

`dumpsys meminfo`, PSS:

| Metric | Value |
|---|---:|
| Total PSS | **244,883 KB (~239 MB)** |
| Java heap | 109,372 KB |
| Native heap | 52,084 KB |
| Unknown | 63,552 KB |

Internal thresholds used for this D-prep: cold start <3 s, lookup <100 ms,
PSS <512 MB. The APK passes all three on the emulator. Memory is the main risk:
the 14 MB TSV expands to roughly 239 MB PSS. Do not move to SQLite without a
measured need, but treat memory as a D check on the physical device.

### Availability during the first ~3 s

- Warm-up starts in `AppViewModel.init`; the normal first card tap after
  navigation uses the loaded core (11 ms analyze).
- A deliberately fast tap while the pack was still parsing waited for the
  remaining lazy load: the analyze completed at 12 ms immediately after
  `languageCore load` finished; the observed wait was ~1.1 s. No ANR.
- Therefore the normal flow is covered, but there is **no strict guarantee**
  that a tap in the first ~3 s never waits for the remaining parse. If a hard
  guarantee is required, the follow-up is to gate reader entry/show a
  dictionary-loading state; that was not added in this no-new-dev-cycle pass.

## 4. Tests in the final code

- core JVM: **44/44 PASS** with real pack + owner TXT, including the new
  real-pack selection, natural-set and diagnostic tests.
- app JVM: **16/16**.
- instrumentation: **22/22**, including full ReaderController → Language Core →
  Card DTO paths and offline preflight.
- Audit counts and scope correction: [TEST-COUNT-AUDIT.md](TEST-COUNT-AUDIT.md).

## 5. Ordinary-text coverage/runtime

Owner-supplied file:
`experiments/06-integration/INT1/research/fixtures/05_lectura_cotidiana_a2b1_utf8.txt`

- 895 words, 5,343 bytes, UTF-8, 13 paragraphs;
- SHA-256 `6653bc2ca63e85c44d7686fc290b900905c8bf42a19d3c37bccca9a281fca0cd`;
- used for measurement only, not as a gold corpus and not for ranking.

### Form coverage (`research/coverage.py`)

| Metric | Result |
|---|---:|
| Tokens | 895 |
| Unique tokens | 421 |
| Word-covered | 875 (97.8%) |
| Expression-only | 0 (0.0%) |
| Missing | 20 (2.2%) |

Missing forms: `caminaban`, `visitaba`, `acompañarlo`, `sonara`,
`despertador`, `llovia`, `caminaron`, `apuntaba`, `compartieron`,
`descansaban`, `descubria`, `cambiaban`, `sentaron`, `permanecieron`,
`prestaba`, `toldo`, `vendian`, `pertenecian`, `empanadas`, `comprobara`.

These are inflected/clitic forms and several unaccented spellings (`llovia`,
`descubria`, `vendian`, `pertenecian`), not necessarily absent lemmas. The pack
has no full inflection index, so they are Missing as forms.

### Runtime (`OrdinaryTextAuditTest`)

| Metric | Result |
|---|---:|
| Tokens analyzed | 895 |
| Resolved | 635 (70.9%) |
| Ambiguous | 240 (26.8%) |
| Missing | 20 (2.2%) |
| Error | 0 (0.0%) |
| Elapsed | 59 ms |
| Average | 65 µs/token |

This is a **JVM core** run with the pack already constructed; it excludes the
Android pack-load cost. Android emulator measurements are separately: pack load
2.95–3.84 s in the background, 11 ms first card analyze, 1 ms warm lookup.

**Resolved is not correctness.** 635 Resolved means the core chose a meaning
without returning Ambiguous/Missing; it does not prove the meaning is right.
No sentence-by-sentence gold review was performed. The text was not used to
adjust ranking rules.

### Why the 20 forms are Missing

Source analysis: [results/ordinary-text-missing-analysis.tsv](results/ordinary-text-missing-analysis.tsv).

| Cause | Count | Forms |
|---|---:|---|
| Source form exists, but is absent from the 14 MB subset; **lemma is in the pack** | 17 | 13 exact inflected/clitic forms + 4 accented-only spellings |
| Lemma/meaning itself is absent from the subset | 3 | `despertador`, `toldo`, `empanada` (`empanadas`) |

The 17 with a present lemma are a **form→lemma linkage gap**, not a missing
dictionary meaning: e.g. `caminaban`→`caminar`, `compartieron`→`compartir`,
`sentaron`→`sentar`, `llovía`→`llover`. The 4 unaccented spellings are
`llovia`, `descubria`, `vendian`, `pertenecian`; the source has accented forms
and the lemmas are present. `acompañarlo` is a clitic form.

The 3 without a lemma are genuine subset-coverage gaps: `despertador`
(alarm clock), `toldo` (awning), `empanada` (empanada) were not selected by the
target-word + top-20k-form rule. A morphology index would recover at most the 17;
it would not recover these 3.

No ranking or morphology change was made in this measurement cycle.

Reproduce:

```sh
python3 experiments/06-integration/INT1/research/coverage.py \
  --pack experiments/06-integration/INT0/core/src/main/assets/int1-english-pack.tsv \
  --expressions experiments/06-integration/INT0/core/src/main/assets/int1-english-expressions.tsv \
  --text experiments/06-integration/INT1/research/fixtures/05_lectura_cotidiana_a2b1_utf8.txt
```

```sh
INT1_EN_PACK=core/src/main/assets/int1-english-pack.tsv \
INT1_EN_EXPRESSIONS=core/src/main/assets/int1-english-expressions.tsv \
INT1_ORDINARY_TEXT=../INT1/research/fixtures/05_lectura_cotidiana_a2b1_utf8.txt \
./gradlew --offline --no-daemon :core:testDebugUnitTest \
  --tests '*OrdinaryTextAuditTest*' --info
```

## 6. Signature and User DB update

Verified against the supplied V3 APK
`reader-huider-int0-2e64f912.apk`:

| Check | Result |
|---|---|
| Package | both `net.awkay.spanishreader.integration` |
| Signer | both Android Debug, cert SHA-256 `d918f15699f0ac491cec1f67c222a1d34f05d05080760fa685eb49bf7f7f1cae` |
| versionCode | V3 `1` → D `2` → 0.3.0 `3` |
| User DB | `int0-user.db`, schema/user_version `1`; no migration |

Emulator upgrade test (not a physical test):

1. installed V3, created one document, one lookup event and one reading-progress row;
2. `adb install -r` the D APK (no uninstall);
3. re-opened and pulled the DB: documents `1`, lookup_events `1`,
   reading_progress `1`, user_version `1` — unchanged;
4. History showed the preserved `ventana · window` row after the update.
5. Repeated the in-place update from the D 0.2.0 APK to 0.3.0; the same DB
   counts and user_version `1` remained.

Full evidence: [results/v3-update-preservation.md](results/v3-update-preservation.md).

**Do not uninstall the old app.** The expected path is an in-place update. If the
phone reports a signature mismatch, stop and report it; do not delete the app or
clear data. Since the V3 and D certificates match, this should not occur.

## 7. Manual install without ADB

Full five-check sheet: [D-TEST-0.3.0.md](D-TEST-0.3.0.md).

1. Copy the APK file to the S25 Plus by any non-ADB channel (USB MTP, cloud,
   file manager). The file is debug-signed; Android will warn about an unknown
   app.
2. Allow “install unknown apps” for the file manager/browser used to open it.
3. Install `app-debug.apk`; confirm version `0.3.0-int1` (versionCode 3).
4. Open Reader Huider, import an ordinary Spanish UTF-8 TXT, and read.
5. Tap a word: card should show English, alternatives and “More”.
6. Check outside tap / Back / X close the card and keep the reader.
7. Put the phone in airplane mode **and turn Wi-Fi off**; press the manual
   DeepSeek action. Expect an immediate explicit offline error, no stuck
   “Talking to DeepSeek…”, and no response. With Wi-Fi still connected the app
   is legitimately online and may send the request.
8. Optionally record memory/latency with developer tools; the emulator baseline
   is above.

## 8. Internal-only warning

This APK contains real PoC 02-derived dictionary data with unresolved
licences/provenance. Do not publish, upload, share with testers or distribute it
until the owner resolves the licence. The debug certificate is not a release
identity. PoC 02 variant A remains unmodified; its SHA-256 is
`07bf8e49d6d8169877adc12de90af53d80174acad615fc761844c2d2811aedc9`.

No 100% accuracy claim is made: the C/holdout English labels are agent drafts and
the pack is corpus-targeted. See [PACK-SELECTION.md](PACK-SELECTION.md).
