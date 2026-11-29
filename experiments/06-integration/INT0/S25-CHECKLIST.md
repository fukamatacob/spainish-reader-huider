# Samsung Galaxy S25 Plus — INT0 manual checklist

**Device status:** **V3 DEVICE TESTED — PARTIAL.** V3 (`2e64f912…`) is accepted
as the basis for the next iteration, but INT0 is not fully accepted. Owner-reported
PASS on V3:

- `01_espanol_ventana_utf8.txt` — ordinary TXT + local `ventana` translation;
- `02_espanol_largo_utf8.txt` — 2,500 paragraphs + scrolling (position restore was
  not separately itemized);
- History write/display; previous-build history survived the Update;
- `03_parrafo_excesivo_utf8.txt` — oversized paragraph without ANR.

Open defects, **not fixed**:

- offline DeepSeek recognition — **FAIL**;
- closing the quick popover by tapping outside — **FAIL**.

`04_sinteticheskij_windows1251.txt` has no separate screenshot confirmation;
clarify whether the scenario was run. There is **no separate V4**: the next single
build is **INT1**, combining these fixes with Language Core. The defects remain in
the [INT0 backlog](BACKLOG.md) until INT1 is built and tested. Do not record a
full DEVICE PASS.

Owner report: [results/physical-s25-txt.md](results/physical-s25-txt.md)

Prepared transfer package: [device-smoke/README.md](device-smoke/README.md)
(V3 APK, the official ChatGPT TXT set, ADB push script). The official set uses
exact filenames `01_espanol_ventana_utf8.txt`, `02_espanol_largo_utf8.txt`,
`03_parrafo_excesivo_utf8.txt`, `04_sinteticheskij_windows1251.txt`; earlier local
`small-ventana.txt` / `large-synthetic-2500.txt` were superseded. ChatGPT is the
sole source for the current set; the supplied ZIP SHA-256 is
`47a980e5e49a4ec9…31bc362fc491` (ellipsis as supplied). Once copied to
`device-smoke/official-set/`, the files are the permanent reference set; manual
phone testing does not require a Mac copy, only the local scripts do.

## Install

```sh
export READER_HUIDER_ROOT="${READER_HUIDER_ROOT:?set to the ReaderHuider project root}"
export ANDROID_HOME='<local Android SDK>'
export PATH="$ANDROID_HOME/platform-tools:$PATH"
adb devices -l
adb install -r \
  "${READER_HUIDER_ROOT}/worktrees/integration-00-vertical-slice/experiments/06-integration/INT0/device-smoke/reader-huider-int0-2e64f912.apk"
adb shell am start -W -n net.awkay.spanishreader.integration/.MainActivity

# Or, for the prepared package (refuses emulators and verifies the APK hash):
# cd experiments/06-integration/INT0/device-smoke && ./push_and_install.sh
```

Use a debug build only for this technical slice. Record the exact APK SHA-256
(`results/apk-sha256.txt`) and device build/firmware.

## Owner-reported physical TXT result — first build, 2026-11-28

Source: owner report from a ChatGPT conversation; not independently observed by
OpenCode. Device firmware/build was not supplied.

| Check | Result |
|---|---|
| Ordinary UTF-8 TXT import | PASS |
| Spanish characters and paragraphs | PASS |
| Reading and scrolling | PASS |
| Document survives app restart | PASS |
| Exact scroll position restore | **PARTIAL on the first tested build** |
| Local dictionary in airplane mode | PASS (owner observed) |
| Visible history / learning highlight | **OBSERVED NONE** (owner; not instrumented) |
| Manual DeepSeek call without internet | **OBSERVED ISSUE** on tested build: “Talking to DeepSeek…” without timely clear error. Fixed in the new build by an offline preflight; device confirmation pending. |
| `comió` / `vino` / `guagua` | **NOT TESTED** |
| Popover survives restart | Not required; it disappears |

### Position-restore follow-up — V2 second build (historical)

The owner reported that returning to the stopping place worked with sufficient
accuracy on the **V2 second build** — **PASS**. Line-level is sufficient;
pixel-level, `scroll_offset_px` and User DB v2 are not required. That **V2** task
is closed.

**Do not transfer this PASS to V3.** V3 substantially rewrote the Reader with
`LazyColumn`/`LazyListState`; scrolling and line anchoring are a new mechanism.
V3 was later device-tested: the long TXT/scrolling result is **PASS**, but position
restore was **not separately itemized** in that result summary. Do not infer a
standalone V3 position PASS. The V2 confirmation did not state an APK hash; the V3
APK is `2e64f912…`.

Before the follow-up, the first build's top of the screen ended with a paragraph
about Sunday plans; after reopening it began at “Más tarde, fueron a una tienda…”,
slightly lower. The document and a position were saved, but not the exact top line.

The anchor implementation was investigated and improved in this worktree (line
top + gap target; the post-R3 Reader uses `LazyListState`); see
[results/anchor-restore.md](results/anchor-restore.md). Line-level is accepted
for INT0 and Alpha; no User DB v2 migration is planned. The first build was
PARTIAL; the **V2** second build's position restore was **PASS (owner-reported)**.
V3 uses `LazyColumn`; its position restore was not separately itemized in the V3
result. The V3 run is **DEVICE TESTED — PARTIAL** overall, with two open defects
(offline recognition and outside-tap popover).

**Not established by this physical report:** exact cause of the offline DeepSeek
message timing; exact cause of the absent visible history/highlight; behavior of
the specific words `comió`/`vino`/`guagua`; rotation/font changes; other devices.

## V3 result summary — do not repeat unrelated checks

| Scenario | V3 result |
|---|---|
| `01_espanol_ventana_utf8.txt` — ordinary TXT + `ventana` translation | **PASS** |
| `02_espanol_largo_utf8.txt` — 2,500 paragraphs + scrolling | **PASS** (position not separately itemized) |
| History write/display + previous-build migration | **PASS** |
| `03_parrafo_excesivo_utf8.txt` — oversized paragraph | **PASS** |
| `04_sinteticheskij_windows1251.txt` — Windows-1251 | **NOT CONFIRMED** — no separate screenshot; clarify whether run |
| Airplane + **Clarify with AI** | **FAIL** — open defect |
| Outside-tap popover close | **FAIL** — open defect |

Windows-1251 note: INT0 supports UTF-8/UTF-16 plus an explicit Windows-1252
fallback, not Windows-1251. If the scenario was run, record whether it imported
with a Windows-1252 ambiguity warning/garbled text or was rejected; correct
Cyrillic decoding is not claimed.

## INT1 — next single build

There is no V4. V3 is the basis, and the two defects remain in the
[INT0 backlog](BACKLOG.md) until INT1 is built and tested. INT1 combines:

- popover/Word card: outside tap closes and clears highlight; another word
  replaces the card; Back closes without leaving Reader; X/Back/outside close the
  full card; regression tests after `LazyColumn`;
- offline DeepSeek: no connection vs unreachable DNS/server/route; clear messages
  with retry; local card stays usable; technical DNS detail only in logs;
- Language Core: local lookup/lemmatization, contextual ranking, new word card,
  quality Russian meanings (English optional), alternatives, calibrated confidence
  only, LookupEvent/learning-highlight link;
- one owner build for the complete user scenario, with correctness-of-meaning
  checks on a limited representative text set; no mass automatic translation of
  English glosses.

Do not re-run unrelated V3 checks before INT1. No new DeepSeek task, no Codex, no
push/merge, no paid live requests, no ledger changes. PoC 02 remains variant A;
do not distribute a legally unconfirmed combined database.

## Full offline checklist (not yet run on the physical device)

1. Open Library. It should show the empty state on a clean install.
2. Tap **Paste text**, **Use sample text**, then **Save and read**.
3. The Reader opens with Spanish accents and paragraph structure.
4. Single-tap `comió`; a compact local card shows an English gloss and a blue
   focus bubble. No network is used.
5. Double-tap the same word; the full card opens without a second lookup.
6. Close the card and tap `vino`; the card must show multiple meanings/candidates,
   not one confident translation. Select a candidate and confirm the card updates.
7. Tap `guagua`; it must show the limited-dictionary missing state, not a fabricated
   translation.
8. Scroll, close the Reader, force-stop the app, relaunch. The document remains,
   position is restored (or a documented safe position), and History contains the
   successful local lookups from steps 4–6.
9. Open History; verify the surface form, gloss/candidates, document title and
   timestamp. Failed/missing/AI actions must not appear.
10. Load a TXT file from Downloads. UTF-8 and UTF-16 BOM files must preserve accents
    and blocks; a Windows-1252-only file should either decode with an explicit
    ambiguity message or show a clear error.
11. With no API key, open the full card and press **Clarify with AI**: it must return
    a clear “not configured” message and make no request.
12. Add a test key only with the owner’s explicit approval. Press **Clarify with AI**
    once; verify loading/success/error and that no request occurs on open, tap,
    scroll, card expansion or app restart.
13. Revoke/delete the key; verify the next AI action is blocked and the local reader,
    dictionary and history still work.

## Temporary INT0 limits — not Alpha requirements

- At most **50,000 UTF-16 units per paragraph**.
- At most **2,000,000 UTF-16 units per document**.

These are temporary safety limits for the INT0 Reader. They must not be copied
into Alpha requirements automatically; Alpha needs its own paging/document-size
design. The official 2,500-paragraph `02_espanol_largo_utf8.txt` should stay
within them; `03_parrafo_excesivo_utf8.txt` is expected to exceed the paragraph
limit and be refused explicitly.

## Constraints

- Do not import a real personal book or paste private text into this test unless the
  owner approves it; the sample and synthetic TXT are sufficient.
- Do not commit device logs containing private text or keys.
- Do not call the API automatically or run a paid stress test.
- If the physical device is unavailable, record `BLOCKED DEVICE`; do not convert
  emulator results into a device claim.

## Current emulator evidence

- API 36 arm64 AVD `reader-poc01-s25`, Android 16. Not a physical-device result.
- APK installed and launched; **92/92** tests passed (test XML in `results/test-xml/`).
- Paste/sample -> Reader -> `comió` local card -> full card -> History verified.
- `vino` ambiguous popover showed both candidates; selecting `wine` promoted the
  same event (`AMBIGUOUS -> RESOLVED USER_SELECTED`).
- `guagua` showed the limited-dictionary state and created no history.
- Force-stop/relaunch preserved the document and three successful lookup events.
- A 1,200-word TXT imported through Downloads; scrolling saved `198‰`; relaunch
  did not overwrite the saved anchor passively.
- Anchor restore fix: on the emulator, a top paragraph start and a gap/edge case
  were re-opened at the saved line rather than the next paragraph; the
  line-level result is shown in `results/screenshots/10–13`.
- Post-R3 lazy Reader: a local 2,500-paragraph / 1,617,498-unit emulator probe
  opened without ANR and restored the saved paragraph on back/reopen. The official
  V3 `02_espanol_largo_utf8.txt` later passed import/scrolling on the physical
  device; position was not separately itemized. A 2,000,000-unit single paragraph
  was rejected explicitly on the preceding build with the same guard; the guard is
  unit-tested in the 92-case run.
- Offline AI preflight: the emulator showed “No internet connection. Connect and
  retry.” with a disposable key and no request. **This did not hold on the physical
  V3 test:** offline recognition is a known FAIL and an INT1 backlog defect.
- Final-build History: `ventana` created one committed event and appeared in
  History; missing `Párrafo` and the offline AI error created none.
- Physical V3: ordinary TXT/`ventana`, long TXT/scrolling, History and oversized
  paragraph PASS; offline recognition and outside-tap popover FAIL; Windows-1251
  not confirmed. V3 position was not separately itemized. V2 position PASS is
  historical. See `results/physical-s25-txt.md`, `results/int0-fixes.md`,
  `BACKLOG.md` and `device-smoke/README.md`.
- NUL text is rejected before commit; key draft was not restored after activity
  recreation. The early flow saved no key; the post-R3 preflight used a disposable
  key, made no request and deleted it.
- Local dictionary database and User DB persisted under the app sandbox.
- No real DeepSeek request was made.

**V3 is DEVICE TESTED — PARTIAL. The two known defects (offline recognition and
outside-tap popover closing) remain open in the INT1 backlog and are not fixed.
Independent R4 re-review is BLOCKED (reviewer quota). Emulator evidence is not a
physical S25 Plus PASS; a successful INT1 is the next acceptance point.**
