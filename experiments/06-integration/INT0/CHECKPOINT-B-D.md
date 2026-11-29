# Checkpoints B–D — implementation, R1–R3 fixes and physical TXT report

**Branch:** `task/integration-00-vertical-slice`
**Base:** `00d11dc6e50e2b94fc7f050b478f6065ec1f32ab`
**Implementation commit:** `bbc2b5b668c107e187caaf5c00401e54f89337dd`
**Checkpoint A:** PASS, independent Codex review R9
**Checkpoint D review R1:** `CHANGES REQUESTED` — 5 High + 5 Medium findings; fixed.
**Checkpoint D review R2:** `CHANGES REQUESTED` — 4 High + 2 Medium follow-up findings; fixed.
**Checkpoint D review R3:** `CHANGES REQUESTED` — 2 High + 1 Medium follow-up findings; fixed here.
**Re-review R4:** **BLOCKED — reviewer quota exhausted**; no R4 verdict. No push, merge or live DeepSeek request.

## Scope delivered

- `:core`: shared Document Model/TXT import, one tokenizer, one normalizer, limited
  CC0 dictionary, User DB/repository.
- `:app`: paste/TXT -> Library -> Reader -> local quick popover/full card ->
  progress/history -> optional explicit AI actions.
- `:llm`: adapted PoC 05D DeepSeek client, mock-only tests.
- `:secure`: adapted PoC 05E Android Keystore storage/session.
- No Markdown/EPUB/URL, Visual Grammar, TTS, full dictionary or contextual NLP.

## R1 findings and fixes

| # | Sev. | R1 finding | Fix in this worktree | Evidence |
|---|---|---|---|---|
| 1 | High | History could be recorded before the matching candidate row was visible | The candidate row reports visibility in screen coordinates against the Reader viewport and ancestor card/popup bounds. The effect is keyed by session/display version, and selection no longer admits a payload itself. One serialized write mutex and the repository transaction make the write idempotent. | `ReaderScreen.kt` candidate visibility modifier; `ReaderController.admit`; `lateVino…` with pre-ack selection; manual popover/full-card flow |
| 2 | High | A late `vino` promotion could replace `comió`'s gloss | `selectCandidate` captures the session/candidate, awaits the admitted write and promotes that event. UI updates are gated by the same active session/generation; a new focus cannot be overwritten. | `lateVinoPromotionCannotReplaceTheNextWordResult` |
| 3 | High | Passive restore/gap scrolling could overwrite progress; lifetimes could collide | The lifetime and saved anchor are reserved before the Reader is published. Progress saves only after user scroll/pause/leave; input sequences are reserved before debounce so a delayed save cannot outrank an explicit one. Gap resolution uses adjacent text, never the first block fallback. | `paragraphIndexAtScroll` unit tests; `progressRestoresAndNewLifetime…`; `lifetimesAreDistinct…`; manual 198‰ before/after relaunch; delayed-open probe in R2 |
| 4 | High | Largest accepted TXT could exceed CursorWindow or be truncated at NUL | Library uses metadata-only rows. Source and block text are read in bounded chunks/pages; progress validation uses the same reader. NUL is rejected before import commits. | `largestAccepted…` (1.2M `á`), `trueCharacterCap…` (2M `á`), `nearByteCap…` (4,999,998-byte `€` text), `nulTextIsRejected…`; manual long TXT |
| 5 | High | DeepSeek key draft entered Android saved state | Settings uses plain `remember` (not `rememberSaveable`), clears on submit and exit, and tests activity recreation. | `keyDraftIsNotRestoredAfterActivityRecreation` |
| 6 | Medium | Concurrent same-session writes could race; retries compared only the digest | Existing-session lookup and insert are inside one transaction. A retry compares the complete frozen display row and ordered candidates, including context, timestamp, source and trigger. | 4-way `concurrentRetries…`; `retryWithChangedTimestamp…` |
| 7 | Medium | Context could come from the wrong sentence or use incompatible offset units | `SentenceSegmenter.boundsAt` returns block-relative bounds; the controller clips with sentence-relative token offsets. The repository reconstructs the same deterministic context for the exact token offsets and checks UTF-16 boundaries, normalization, token slice and block hash. Clipping now always makes progress at surrogate boundaries. | `sentenceRelativeClipping…`, `clippingTerminates…`, `longSecondSentence…`, `supplementaryCharacter…`, `contextFromAnotherOccurrence…` |
| 8 | Medium | Missing words produced blank success; whitespace snapped to words | Empty results become `LookupUi.Missing` with no acknowledgement. The caret offset is accepted only if the pointer is inside that glyph's box; otherwise offset-1 is tested, so both halves of whitespace/punctuation fail. | `missingWordNeverCreatesHistory`; `whitespaceBetweenWordsDoesNotSnapToAToken`; manual `guagua` |
| 9 | Medium | Cancelled AI actions could update a closed/newer card; retry always clarified | Cancellation is rethrown; results are gated by session, card visibility, action generation and the captured AI action. Errors retain `CLARIFY`/`TRANSLATE` for the correct retry. | `ReaderController.startAi`; `missingKeyReturnsExplicitConfigurationError…` |
| 10 | Medium | Blank or NUL TXT was committed | Both paste and TXT paths call `requireImportableDocument` (readable blocks + no NUL) before saving. | `zeroBlockDocumentIsRejected…`; `nulDocumentIsRejected…` |

## R2 follow-up findings and fixes

| # | Sev. | R2 finding | Fix | Evidence |
|---|---|---|---|---|
| 1 | High | Candidate selection could admit before visibility; quick popover used the full window; a same-bounds cache result could miss acknowledgement | Selection requires an already admitted session. Quick-popover row bounds are translated to screen coordinates and intersected with the Reader viewport. Visibility effects are keyed by session/display version and coordinate offset. | `ReaderController.selectCandidate`; `ReaderScreen.candidateVisibilityModifier`; manual popover/full-card; pre-ack selection test |
| 2 | High | Delayed lifetime reservation allowed writes under the default ordinal | Lifetime and restore happen before `readerDocument` is published; the input sequence is reserved before debounce; explicit saves reserve their own sequence. | R2 delayed-open probe; manual 198‰ restore; `lifetimesAreDistinct…` |
| 3 | High | NUL in accepted TXT was silently truncated by SQLite TEXT functions | Import rejects NUL in source and block text; repository also rejects it. True character and near-byte caps are tested. | `nulTextIsRejected…`, `nulDocumentIsRejected…`, `trueCharacterCap…`, `nearByteCap…` |
| 4 | High | Context clipping could not terminate when the left edge was a high surrogate | `ceilBoundary` advances by a whole code point and the loop rejects non-advancing trims. | `clippingTerminatesWhenTheLeftEdgeIsAHighSurrogate` |
| 5 | Medium | Repository compared UTF-16 offsets to SQLite character counts and accepted another occurrence's context | Range checks use the reconstructed Kotlin string length; repository recomputes the exact sentence-relative context for the token. | `supplementaryCharacterBeforeTokenUsesUtf16Bounds`; `contextFromAnotherOccurrenceIsRejected` |
| 6 | Medium | Primary tap path could still select the next word from whitespace | Every caret candidate must be inside the pointer glyph box; offset-1 is only a fallback for the glyph under the finger. | `ReaderScreen` onTap; `ReaderModelsTest` exact-range test; manual whitespace tap |

R1 #2, #5, #6, #9 and #10 were already addressed in R2's assessment. R2 also
confirmed the 76-case XML, APK hash/signature/assets and CC0 fixture rebuild.
The S25 status was later updated by the owner-reported TXT result below.

## R3 follow-up findings and fixes

| # | Sev. | R3 finding | Fix | Evidence |
|---|---|---|---|---|
| 1 | High | Popup visibility double-counted the host's in-window offset; two pairwise intersections could admit zero joint area | Window origins are `screen - inWindow`; candidate row, ancestor and viewport are converted to one screen space, and one positive joint intersection is required. | `ReaderScreen` coordinate conversion; `hasPositiveJointIntersection`; `jointVisibilityRequiresOneCommonPositiveArea`; manual popover/full-card |
| 2 | High | A rapid reopen could restore stale progress while an explicit leave save was in flight | `showLibrary` awaits the controller's latest progress write before closing/switching. Controller progress writes are serialized and the repository has per-document progress locks; restore/begin/save share the lock. | `ReaderController.awaitPendingProgress`; `explicitAnchorIsCommittedBeforeTheNextReaderLoads`; manual 198‰ restore; R3 delayed-reopen probe |
| 3 | Medium | Pre-fix NUL rows were silently truncated by the batch `length/substr` reader | Both chunked and batched reads check `instr(column, char(0))` before reconstruction and throw an explicit recovery error without modifying the row. | `preFixNulBlockIsRejectedWithoutLosingTheRow`; `nulTextIsRejected…`; `nulDocumentIsRejected…` |

The 86-case evidence was rerun with `--rerun-tasks` (no retained LLM/secure XML). Cap
tests are repository/importer evidence; the exact 5 MiB byte cap cannot be combined
with the 2,000,000-unit cap for BMP text, so the near-cap test uses 4,999,998 bytes.

Additional R1 cleanup: `busy_timeout` now advances its cursor; the APK asset
inventory includes OkHttp's `assets/PublicSuffixDatabase.list` (not dictionary or
NLP data). API 26 migration/rollback remains unverified.

## Verification

Command (all offline, ARM64 emulator for Android tests):

```sh
./gradlew --offline --no-daemon :core:testDebugUnitTest \
  :core:connectedDebugAndroidTest :llm:testDebugUnitTest \
  :secure:testDebugUnitTest :secure:connectedDebugAndroidTest \
  :app:testDebugUnitTest :app:connectedDebugAndroidTest :app:assembleDebug
```

| Suite | Tests | Result |
|---|---:|---|
| Core JVM | 13 | PASS |
| Core Android | 17 | PASS |
| LLM JVM mock | 3 | PASS |
| Secure JVM | 29 | PASS |
| Secure Android | 11 | PASS |
| App JVM | 3 | PASS |
| App Android/Compose | 10 | PASS |
| **Total** | **86** | **86/86 PASS (forced rerun)** |

Test XML: `results/test-xml/`.

## Post-R3 INT0 fixes

After R3, three owner/ChatGPT priorities were implemented in commit
`645d075e60a78be8b3a1abf436cf3b8b13220991`:

- lazy paragraph rendering (`LazyColumn`) plus a `50,000`-unit single-paragraph
  limit and a `2,000,000`-unit total/legacy guard; oversized input now fails
  explicitly instead of freezing the Reader;
- validated-network preflight for explicit DeepSeek actions, with the message
  “No internet connection. Connect and retry.” and no HTTP request;
- final-build verification of LookupEvent/History and confirmation that no
  in-text learning highlight is implemented.

Fresh forced-rerun evidence: **92/92** tests (54 JVM + 38 Android), 0 failures.
New APK: **19,879,446** bytes,
SHA-256 `2e64f912d6cce6e93b618903d7d2e6924ceb9ef2408d385291ae45fa277fa13e`.
Details and limits: [results/int0-fixes.md](results/int0-fixes.md).

**V2 owner follow-up:** position restore on the **V2 second physical S25 Plus
build** was **PASS** (owner-reported). Line-level is sufficient; pixel-level,
`scroll_offset_px` and User DB v2 are not required, and that V2 task is closed.
V3 moved the Reader to `LazyColumn`, so **V2 PASS does not transfer**.

**V3 physical result: DEVICE TESTED — PARTIAL.** PASS: ordinary TXT/`ventana`,
2,500-paragraph long TXT/scrolling, History including previous-build migration,
oversized-paragraph refusal. **Open defects:** offline DeepSeek recognition FAIL
and outside-tap popover close FAIL. Windows-1251 has no separate confirmation;
V3 position was not separately itemized. The defects remain open in the
[INT1 backlog](BACKLOG.md) and are not declared fixed. No separate V4 is planned.
The V3 transfer package is [device-smoke/README.md](device-smoke/README.md).

**Temporary INT0 limits, not Alpha requirements:** 50,000 UTF-16 units per
paragraph and 2,000,000 UTF-16 units per document. Do not copy these into Alpha
requirements automatically.

## APK (post-R3)

- Path: `app/build/outputs/apk/debug/app-debug.apk`
- Size: `19,879,446` bytes
- SHA-256: `2e64f912d6cce6e93b618903d7d2e6924ceb9ef2408d385291ae45fa277fa13e`
- Signature: v2 debug (`results/apk-signature.txt`)
- Assets: CC0 fixture `36,864` bytes, schema `13,703` bytes, OkHttp public-suffix
  list. No Kaikki/Doozan/full Spanish DB/NLP model.

## Residual risks

- S25 Plus: **V3 is DEVICE TESTED — PARTIAL.** PASS: ordinary TXT/`ventana`,
  long TXT/scrolling, History/migration, oversized-paragraph refusal. Open
  defects: offline recognition FAIL and outside-tap popover FAIL. Windows-1251
  not separately confirmed; V3 position not separately itemized. V2 position PASS
  is historical and does not transfer. INT1 is the next single build and combines
  the two fixes with Language Core; no V4.
- No live DeepSeek request was made; only mock/`NOT_CONFIGURED` paths are tested.
- API 26 initialization/migration and exact device geometry/font/rotation remain
  unverified.
- The dictionary is deliberately tiny; arbitrary words can be missing.
- Independent R4 re-review of these fixes was attempted at `9af53b9` but the Codex
  reviewer quota was exhausted before it produced a verdict. No R4 PASS is claimed.
- A human/independent review is still required before Alpha.


## Physical S25 Plus TXT report

Owner-reported, not independently observed by OpenCode: ordinary UTF-8 TXT import,
Spanish characters/paragraphs, reading/scroll and document persistence PASS; the
tested build's exact scroll restore was PARTIAL. The owner also reported that the
local dictionary worked in airplane mode, saw no visible History/learning
highlight, and saw “Talking to DeepSeek…” without a timely clear error when
manually calling the API offline. Specific words `comió`/`vino`/`guagua` were not
tested. These are observations, not instrumented root causes. See
`results/physical-s25-txt.md`. That first report's position result was PARTIAL.

**Follow-up:** the owner reported **position restore PASS on V2**. Line-level is
sufficient; pixel-level, `scroll_offset_px` and User DB v2 are not required; that
V2 task is closed. **V3 changed to `LazyColumn`; the V2 PASS does not transfer.**
V3 was later device-tested and is **PARTIAL**: the two known defects (offline
recognition and outside-tap popover) remain open for INT1; V3 position was not
separately itemized.

The anchor restore path was changed locally: use line-start/line-top anchors and
choose the nearest gap target instead of the next paragraph. The post-R3 Reader
uses `LazyListState` and scrolls to the paragraph item, then to the saved line.
`DocumentAnchor` and the User DB schema are unchanged. Line-level is accepted for
INT0 and Alpha; pixel-level and User DB v2 are not planned. See
`results/anchor-restore.md`.

## R4 review status

- Attempted independent Codex R4 on detached `9af53b9` / code `e2c2d30`.
- The reviewer returned `ERROR: You’ve hit your usage limit` after gathering source
  evidence; `REVIEW-INT0-D-R4.md` is empty. This is not a PASS or a code finding.
- A second attempt on final `af6f5e6` / code `e2c2d30` also failed immediately
  with the same quota error (2026-11-28 16:42 MSK); see
  `reviews/ReaderHuider-review-int0-d-r4-final/QUOTA-BLOCKED.md`.
- Any future R4/R5 must run against the then-current HEAD; `9af53b9` and
  `af6f5e6d` are stale attempt trees, not the review target.
- The R3 fixes are covered by the forced-rerun 86/86 suite, the geometry test, the
  rapid-reopen controller test, the seeded legacy-NUL test, and manual emulator
  checks. Independent R4 verification remains blocked until reviewer quota resets
  or another reviewer is used.
