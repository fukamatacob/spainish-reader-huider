# Integration 0 — Vertical Slice report

**Status:** **V3 DEVICE TESTED — PARTIAL.** V3 (`2e64f912…`) is accepted as the
basis for the next iteration, but **INT0 is not fully accepted**. Owner-reported
V3 PASS: ordinary TXT/`ventana`/translation, 2,500-paragraph long TXT/scrolling,
History write/display (including history from the previous build after Update),
and the oversized-paragraph refusal. Open defects: offline DeepSeek recognition
**FAIL** and closing the quick popover by tapping outside **FAIL**. Windows-1251
has no separate screenshot confirmation; V3 position restore was not separately
itemized in the result summary. There will be **no separate V4**: the next single
build is **INT1**, combining the two fixes with the Language Core integration.
The V3 defects remain in the backlog and are **not declared fixed** until INT1 is
built and tested. Independent R4 review is **BLOCKED (reviewer quota)**. No live
DeepSeek request was made. This is not Alpha and not a release.

**Branch:** `task/integration-00-vertical-slice`
**Base:** `00d11dc6e50e2b94fc7f050b478f6065ec1f32ab`
**Implementation commit:** `bbc2b5b668c107e187caaf5c00401e54f89337dd`
**Post-R3 INT0 fixes:** `645d075e60a78be8b3a1abf436cf3b8b13220991`
(lazy Reader, import envelope, offline AI preflight)
**Checkpoint A:** PASS, independent Codex review R9 (`REVIEW-INT0-A-R9.md`)
**Checkpoint D review R1:** `CHANGES REQUESTED`; 10 findings fixed.
**Checkpoint D review R2:** `CHANGES REQUESTED`; 6 follow-up findings fixed.
**Checkpoint D review R3:** `CHANGES REQUESTED`; 3 follow-up findings fixed.
R4 re-review was attempted but blocked by reviewer quota; no R4 PASS is claimed.
See [CHECKPOINT-B-D.md](CHECKPOINT-B-D.md).
**Implementation:** B (offline loop), C (on-demand DeepSeek wiring), D (tests/APK)
are present in this worktree. Push/merge were not performed.

## 1. Result

One installable Android app:

`paste/TXT -> Library -> Reader -> local limited dictionary -> User DB position/history -> optional explicit DeepSeek`

Verified on the existing API 36 arm64 emulator:

- paste sample text, save, open Reader, tap `comió`, receive a local English gloss;
- ambiguous `vino` shows both candidates; selecting `wine` promotes the same
  event (`AMBIGUOUS -> RESOLVED USER_SELECTED`);
- missing `guagua` shows the limited-dictionary state and creates no history;
- full card, History list, force-stop/relaunch persistence;
- a 1,200-word TXT restores a saved `198‰` position after a new lifetime without
  a passive overwrite (manual and automated 2M-character / near-5MiB DB tests);
- a 2,500-paragraph / 1,617,498-unit TXT opens in a lazy Reader and restores the
  saved paragraph line; the single-block guard rejects a 2,000,000-unit paragraph
  explicitly instead of causing an ANR (manual on the preceding build, unit-tested
  here);
- TXT file import through the system picker;
- **emulator-only:** offline Clarify returned “No internet connection. Connect
  and retry.” without an HTTP request. On the physical V3 test offline recognition
  **FAILED**; this remains an open INT1 defect and is not claimed fixed;
- no automatic LLM request; no configured key returns a clear error;
- NUL input is rejected before commit; key draft is not restored after activity
  recreation;
- APK installs and launches on ARM64.

On a physical Samsung Galaxy S25 Plus, V3 was tested and is recorded as
**DEVICE TESTED — PARTIAL**:

- `01_espanol_ventana_utf8.txt`: ordinary TXT import and local `ventana`
  translation — **PASS**.
- `02_espanol_largo_utf8.txt`: 2,500 paragraphs and scrolling — **PASS**.
  Position restore was not separately itemized in the V3 result summary; do not
  infer it from the long-TXT PASS, and do not transfer the V2 position PASS.
- History write/display — **PASS**; history from the previous build survived the
  Update.
- `03_parrafo_excesivo_utf8.txt`: oversized paragraph handled without ANR —
  **PASS**.
- `04_sinteticheskij_windows1251.txt`: no separate screenshot confirmation —
  **NOT CONFIRMED**; clarify whether the scenario was run.
- Offline DeepSeek recognition — **FAIL** (open defect).
- Closing the quick popover by tapping outside — **FAIL** (open defect).

The older first build was PARTIAL on position; V2 was PASS on position. V3 moved
the Reader to `LazyColumn`, so the V2 position result is historical only. The two
known V3 defects are carried into the INT1 backlog and are not fixed in the V3
tree. See [results/physical-s25-txt.md](results/physical-s25-txt.md),
[BACKLOG.md](BACKLOG.md) and the official
[device-smoke package](device-smoke/README.md). Emulator/automated results are not
a substitute for device evidence.

## 2. Source and architecture

```text
:app     Compose UI, navigation/state, clipboard/SAF, ReaderScreen
:core    Document Model/TXT decoder, Reader tokenizer, CC0 dictionary lookup,
         User DB/repository, history/anchor logic
:llm     adapted PoC 05D OpenAI-compatible client/service/parser
:secure  adapted PoC 05E Android Keystore store + SecureLlmSession
```

- `:core` has no Compose dependency; dictionary is read-only; User DB is separate.
- One Document Model is used for paste and TXT. No Markdown/EPUB/URL UI.
- One normalizer (`NFC + lowercase`) and one Reader tokenizer are shared by
  Reader/dictionary fixture generation.
- Visual Grammar v1/v2, TTS, contextual NLP, long-press expression detection and
  the full 2.16 GB dictionary are not integrated.

Detailed design and provenance: [ARCHITECTURE.md](ARCHITECTURE.md),
[USER-DB-CONTRACT.md](USER-DB-CONTRACT.md), [PROVENANCE.md](PROVENANCE.md).

## 3. User DB

The Checkpoint A contract was independently reviewed through R9 (PASS). The
implementation uses an app-private `SQLiteOpenHelper` with:

- `documents`, `document_blocks`, `reading_progress`;
- `lexical_units`, `lookup_events`, `lookup_candidates`, `saved_words`;
- immutable display snapshots/finalization triggers, unique candidate ranks,
  active-content unique index, FK restrictions, explicit `display_committed`;
- version tuple (`content_hash`, document model, blocks revision) for anchors;
- no destructive downgrade or fallback.

Only a displayed local result creates a history event. The candidate row itself
acknowledges visibility with the exact session/display version after a positive
intersection with the Reader viewport and card bounds; the controller admits one
frozen payload and one serialized write. Retries compare the complete frozen
display row, not only its digest. Missing/failed/import/scroll/LLM results do not
create events. Ambiguous results remain `AMBIGUOUS` until the user selects a
candidate.

Large source and block text is read with bounded SQLite chunks/pages below the
2 MiB CursorWindow limit, so the largest accepted TXT can be listed, reopened and
saved. Passive restoration is transient; progress is written only after user
scroll/pause/leave, with distinct per-lifetime ordinals.

## 4. Offline dictionary

- Small original **CC0** fixture (`dictionary-fixture/words.tsv`, 59 rows,
  `int0-dict-v1`), generated reproducibly by
  `dictionary-fixture/build_fixture.py`.
- Packaged DB: `assets/int0-dictionary-v1.db`, **36,864 bytes** (APK asset).
- No Kaikki/Doozan/Wiktionary rows, full 2.16 GB DB, UDPipe/OpenNLP model or
  third-party dictionary data are packaged.
- Expected cases: `comió` resolved; `vino`, `fui`, `banco` ambiguous; `guagua`
  absent and reported as missing.
- The fixture is intentionally limited; arbitrary pasted words can be missing.
  No hardcoded fallback translation is used.

## 5. Optional DeepSeek

- One fixed profile: `deepseek`, `https://api.deepseek.com`,
  `deepseek-flash`, thinking disabled, 30 s timeout, zero retries, 4096 output
  tokens.
- Key entered through Settings, stored by the adapted 05E
  `AndroidKeystoreSecretStore`; never in APK/User DB/preferences/logs.
- Explicit **Clarify with AI** and **Translate sentence** actions in the full card.
- `LlmService` on-demand origin, single-flight/cache; no automatic request.
- Missing key -> `NOT_CONFIGURED`; closing/removing focus cancels in-flight work.
- Before an explicit AI action, a validated-network preflight returns
  “No internet connection. Connect and retry.” immediately when offline, without
  calling the HTTP client. No connectivity is monitored or uploaded.
- Mock tests cover payload, missing key and sentence translation; the offline
  preflight is unit-tested and was exercised end-to-end in airplane mode with a
  disposable key. No paid request was made. Live DeepSeek remains untested.

## 6. Tests (final run)

Commands:

```sh
cd experiments/06-integration/INT0
./gradlew --offline --no-daemon --rerun-tasks \
  :core:testDebugUnitTest :core:connectedDebugAndroidTest \
  :llm:testDebugUnitTest \
  :secure:testDebugUnitTest :secure:connectedDebugAndroidTest \
  :app:testDebugUnitTest :app:connectedDebugAndroidTest \
  :app:assembleDebug
```

| Suite | Where | Tests | Result |
|---|---|---:|---|
| Core document/tokenizer/hash/clipping | JVM | 13 | PASS |
| User DB/repository | Android ARM64 emulator | 17 | PASS |
| LLM mock contract | JVM | 3 | PASS |
| Secure credential/session | JVM | 29 | PASS |
| Android Keystore | Android ARM64 emulator | 11 | PASS |
| Reader models / gap, hit-testing and joint visibility | JVM | 3 | PASS |
| ReaderSupport import envelope / OfflinePolicy | JVM | 6 | PASS |
| Compose vertical-slice, controller, import and key flow | Android ARM64 emulator | 10 | PASS |
| **Total fresh** | | **92** | **92/92 PASS (forced rerun), 0 failures/errors/skips** |

Test XML is in `results/test-xml/`. Coverage includes persistence,
idempotent concurrent writes, changed-retry rejection, ambiguity/promotion,
missing lookup, exact-occurrence context, UTF-16/supplementary boundaries,
clipping termination, 2M-character and near-5MiB reopen, NUL rejection, progress
lifetime/sequence ordering, anchor gap/line target selection, whitespace
hit-testing, key saved-state recreation, the oversized-paragraph/total import
envelope, the offline AI preflight, and Compose paste -> Reader -> popover ->
full card. The anchor fix and lazy Reader are additionally verified on the ARM64
emulator with a 2,500-paragraph TXT, back/reopen and force-stop/relaunch; see
`results/anchor-restore.md` and `results/int0-fixes.md`.

## 7. APK and assets

- Path: `${READER_HUIDER_ROOT}/worktrees/integration-00-vertical-slice/experiments/06-integration/INT0/app/build/outputs/apk/debug/app-debug.apk`
- Size: **19,879,446 bytes** (debug; not committed)
- SHA-256: `2e64f912d6cce6e93b618903d7d2e6924ceb9ef2408d385291ae45fa277fa13e`
- Signature: v2 debug (`results/apk-signature.txt`).
- Dictionary asset: `36,864 bytes`; schema asset: `13,703 bytes`; OkHttp
  `PublicSuffixDatabase.list`: `132,737 bytes` (not dictionary/NLP data).
- Full packaged-asset inventory: `results/apk-assets.txt`; forbidden-data scan:
  `results/apk-forbidden-assets.txt` (empty). No Kaikki/Doozan/Wiktionary,
  2.16 GB Spanish DB, UDPipe/OpenNLP/TFLite/ONNX model is packaged.

## 8. Manual scenario evidence

### Owner-reported physical S25 Plus — V3

| Check | Result | Note |
|---|---|---|
| `01_espanol_ventana_utf8.txt` — ordinary TXT, `ventana`, translation | **PASS** | owner-reported |
| `02_espanol_largo_utf8.txt` — 2,500 paragraphs, scrolling | **PASS** | owner-reported; position restore not separately itemized |
| History write/display | **PASS** | previous-build history survived the Update |
| `03_parrafo_excesivo_utf8.txt` — oversized paragraph | **PASS** | owner-reported; no ANR |
| `04_sinteticheskij_windows1251.txt` — Windows-1251 | **NOT CONFIRMED** | no separate screenshot confirmation; clarify whether run |
| Airplane + **Clarify with AI** — offline recognition | **FAIL** | open defect; no fix claimed |
| Close quick popover by tapping outside | **FAIL** | open defect; no fix claimed |
| V3 position restore | **NOT SEPARATELY REPORTED** | `02` long-TXT PASS does not by itself prove position; V2 PASS is historical |

V3 is accepted as the **basis** for INT1, not as a complete INT0 acceptance.
The two known defects are in the [INT1 backlog](BACKLOG.md) and remain open.

### Earlier owner reports (historical)

The first tested build imported ordinary UTF-8 TXT and preserved Spanish
characters/paragraphs, reading/scroll and document persistence, but its exact
position restore was **PARTIAL**. A later **V2** build was reported **position
restore PASS** (line-level sufficient; pixel-level and User DB v2 not required).
That V2 PASS does not transfer to V3 because the Reader moved to `LazyColumn`.
The earlier report also observed no visible in-text History/learning highlight and
an offline DeepSeek “Talking…” state; those observations are not V3 evidence.

### Official V3 physical TXT set — supplied by ChatGPT

The official set uses these exact filenames. ChatGPT is the **sole source** for
the current set. The supplied ZIP SHA-256 is
`47a980e5e49a4ec9…31bc362fc491` (provided with an ellipsis; use the full value
from ChatGPT for byte-level verification). Once copied to
`device-smoke/official-set/`, these files are the permanent reference set and do
not need re-downloading. For manual phone testing, copying them to the Mac is
optional; the Mac copy is only for the local verifier/push scripts. Earlier local
duplicates were superseded.

| # | File / action | V3 result |
|---|---|---|
| 1 | `01_espanol_ventana_utf8.txt` | **PASS** |
| 2 | `02_espanol_largo_utf8.txt` | **PASS** for import/scrolling; position not separately itemized |
| 3 | `03_parrafo_excesivo_utf8.txt` | **PASS** |
| 4 | `04_sinteticheskij_windows1251.txt` | **NOT CONFIRMED** |
| 5 | Airplane + **Clarify with AI** | **FAIL** |
| — | Outside-tap popover close | **FAIL** |

INT0 supports UTF-8/UTF-16 plus an explicit Windows-1252 fallback, not
Windows-1251. The Windows-1251 file may import with a Windows-1252 ambiguity
warning and garbled Cyrillic or be rejected; correct Cyrillic decoding is not
claimed. INT1 must record the exact outcome.

### Emulator

On `reader-poc01-s25` (API 36, arm64):

- Library empty state, paste sample, Reader with accents.
- `comió` quick popover `comer · VERB: ate (preterite of comer)`; focus does not
  change text layout; one resolved lookup is committed.
- `vino` shows both `venir` and `vino` candidates; the full card does not create a
  second event; selecting `wine` promotes the same event.
- `guagua` shows the limited-dictionary state and creates no event.
- History contains only the successful local results; force-stop/relaunch keeps
  the document and history.
- A synthetic 1,200-word TXT imported through DocumentsUI; scrolling saved
  `198‰`; force-stop/relaunch left the durable anchor unchanged.
- Anchor restore after the fix: a paragraph-start anchor re-opened with the same
  top line; a gap/edge anchor restored the previous/nearest line at line level
  (not sub-line pixel-exact). See `results/screenshots/10–13`.
- Lazy Reader: a **local** 2,500-paragraph / 1,617,498-unit emulator probe opened
  without ANR; scrolling and a back/reopen restored the same paragraph. This is
  not the official V3 `02_espanol_largo_utf8.txt`. A 2,000,000-unit single
  paragraph was rejected with an explicit message on the preceding build with the
  same guard; that guard is unit-tested in the 92-case run.
- With no key, “Clarify with AI” returns the explicit configuration error.
- Key draft recreation test passes. A disposable key was saved only for the
  airplane-mode preflight, then deleted; no request was made and the secure-store
  directory was empty afterwards.
- Airplane mode + stored key + **Clarify with AI** showed “No internet connection.
  Connect and retry.” without a network call.
- DB inspection after the final paste flow: 2 committed lookup events (`comió`,
  `vino`), 2 SavedWords, no `guagua` row. An earlier run also recorded `mercado`
  and is shown in the history screenshot.
- Final-build History check: successful `ventana` created exactly one committed
  event and appeared in History; missing `Párrafo` and the offline AI error created
  none. No in-text learning highlight exists in INT0.

Full commands/results: `results/manual-flow.md`. Screenshots:
`results/screenshots/`. Manual checklist: [S25-CHECKLIST.md](S25-CHECKLIST.md).

## 9. Known limitations / not claimed

- **V3 is DEVICE TESTED — PARTIAL**, not a full INT0 acceptance. PASS: ordinary
  TXT + `ventana`, 2,500-paragraph import/scroll, History (including migration),
  oversized-paragraph refusal. **Open defects:** offline DeepSeek recognition and
  outside-tap popover closing. They remain in the backlog and are not fixed until
  INT1.
- Windows-1251 has **no separate screenshot confirmation**; clarify whether the
  scenario was run. Correct Cyrillic decoding is not supported/claimed.
- V3 position restore was **not separately itemized** in the owner result. The V2
  position PASS is historical and does not transfer to V3's `LazyColumn` Reader.
- Pixel-level exactness, a `scroll_offset_px` field and User DB v2 are explicitly
  out of scope; no migration is planned.
- **Temporary INT0 Reader limits, not Alpha requirements:** at most **50,000
  UTF-16 units per paragraph** and **2,000,000 UTF-16 units per document**. They
  protect the current all-in-memory Reader; Alpha needs its own documented paging
  and size design, and these numbers must not be copied into Alpha requirements.
- History is populated correctly; no in-text learning highlight is implemented in
  INT0. Connecting LookupEvent to a learning highlight is INT1 scope.
- No real DeepSeek live request; key setup/AI success path is mock-tested only.
  No new DeepSeek task is started while the two defects are open.
- Independent R4 review of the R1/R2/R3/post-R3 fixes is **BLOCKED (reviewer
  quota)**; no R4 PASS is claimed.
- API 26 initialization/migration and exact device geometry remain unverified.
- Dictionary is a tiny CC0 fixture; no full Spanish coverage.
- No contextual NLP, long-press expression selection, decay, full Vocabulary,
  Markdown/EPUB/URL, TTS, Visual Grammar, backup/export or release signing.
- Reader uses system Serif/Sans placeholders, not approved Literata/Manrope files.
- Popover can overlap preceding lines near the top; exact font/rotation geometry on the S25 is unverified.
- No release/R8/signed artifact; debug APK only.
- Emulator timing/performance is not a device benchmark.

## 10. Next checkpoint proposal — INT1

Do **not** build a separate V4. V3 is the basis; INT1 is the next single build
and combines the two fixes with the Language Core. The defects are not declared
fixed until INT1 is built and physically tested.

1. **Popover/Word card fix:** outside tap closes and clears the highlight; another
   word replaces the content; Back closes the card without leaving the Reader; the
   full card closes with X, Back and outside tap. Reproduce the `LazyColumn`
   regression first and add tests for outside tap, Back, X and replacement.
2. **Offline DeepSeek fix:** distinguish no usable connection
   (“No internet connection”) from a validated connection whose DNS/server/route
   is unreachable (clear connection error with retry). Keep the local card
   functional; keep `host resolution failed` in diagnostic logs only. Establish
   why preflight missed the request, accounting for airplane mode not disabling
   Wi-Fi and Wi-Fi not guaranteeing DeepSeek reachability.
3. **Language Core in the same INT1:** local lookup/lemmatization, contextual
   ranking, a new word card, quality Russian meanings (Russian primary, English
   optional), alternatives, calibrated confidence only, and the
   LookupEvent/learning-highlight link. Do not mass-translate English glosses
   without a separate design/quality review.
4. **INT1 acceptance:** full offline translation on a limited but representative
   text set, checking **correctness of meanings**, not just response presence.
   Produce **one** next build for the owner to test the whole user scenario.
   Automated tests/emulator checks are required for the two technical fixes; a
   finished Alpha is not.
5. **Legal/provenance:** do not distribute a legally unconfirmed combined
   database. Continue preparation for legal review. Keep PoC 02 on **variant A**;
   no DB change or publication.
6. No new DeepSeek task, no Codex, no push/merge, no paid live requests, and no
   ledger changes. Language Core research may continue until 2026-11-30
   independently of R4.
