# INT0 Architecture — Checkpoint A

**Status:** Checkpoint A PASS (independent Codex review R9, 2026-11-28).
**Base:** `00d11dc6e50e2b94fc7f050b478f6065ec1f32ab`
**Scope:** one installable APK for the vertical slice; not Alpha.

## 1. Decisions at a glance

| Area | Decision |
|---|---|
| UI | One `:app` Android application, Kotlin + Jetpack Compose, Terra Bento theme |
| Modules | `:app`, `:core` (Android library), `:llm` (Android library, adapted 05D), `:secure` (Android library, adapted 05E) |
| Document input | Paste + TXT only; BOM-aware decoder and `TxtImporter` adapted from PoC 05A |
| Reader | One `Text` per paragraph/block, real `TextLayoutResult` hit testing, adapted PoC 04 interaction model |
| Dictionary | Small CC0 fixture SQLite read-only asset; no 2.16 GB database in Git/APK |
| User data | Separate app-private SQLite DB implemented with `SQLiteOpenHelper` + explicit migrations |
| LLM | One fixed DeepSeek connection, `LlmService` 05D, `SecureLlmSession`/Keystore 05E, explicit actions only |
| NLP | No contextual NLP or long-press phrase detection in INT0; local dictionary candidates only |
| Visual Grammar | Not integrated; v1/v2 untouched and preserved for Beta |
| Packaging | One debug APK (installable) and an unsigned/release diagnostic build if feasible; APK never committed |

## 2. Module graph

```text
:app (Compose UI, ViewModels, navigation, SAF/clipboard)
  ├── :core (Document Model, tokenizer, dictionary, User DB, repositories)
  ├── :llm (OpenAI-compatible DeepSeek client; no Android UI)
  └── :secure (Android Keystore secret store + SecureLlmSession)
        └── :llm
```

Dependency direction is one-way. `:core` has no Compose dependency and no dependency
on `:app`, `:llm` or `:secure`. `:llm` has no Android UI and no User DB dependency.
`:secure` depends on `:llm` and Android Keystore APIs only.

The four modules produce one APK. Modules are separated for testability and to keep
language/data code out of the UI, not to create a second product.

## 3. Runtime data flow

### 3.1 Import

```text
clipboard string ───────────────┐
SAF .txt bytes -> TextDecoder ──┼-> TxtImporter -> Document
                                │      (blocks, stable IDs, UTF-16 spans)
                                └-> UserRepository.importDocument()
                                       transaction: documents + document_blocks
```

- Paste uses the decoded string directly; TXT uses `TextDecoder.decode` with strict
  UTF-8, UTF-8/UTF-16 BOM support and an explicit Windows-1252 fallback policy.
- Markdown/EPUB/URL adapters are not reachable from the INT0 UI.
- Empty input is rejected at the UI boundary; `TxtImporter` remains tolerant for
  diagnostics but the save action requires at least one non-blank block.
- Duplicate import: the app computes `Document.contentHash`; an active document with
  the same hash is **opened**, not copied. The unique active-content index and the
  insert transaction make concurrent imports return the same committed document ID.
  A future soft-deleted match is not active; INT0 may create a new active document.
- Import never creates a `LookupEvent`.

### 3.2 Library

```text
UserRepository.observeLibrary()
  documents ordered by last_opened_at / created_at
  reading_progress joined by document_id
```

The Library shows:

1. Continue card for the most recent unfinished document.
2. Two Bento actions: Paste text, Load TXT. URL/Generate/Markdown/EPUB are absent.
3. “Reading now” list and “Want to read” list, with progress.
4. Bottom navigation: Library and Vocabulary/History.

No covers, images or network state are required.

### 3.3 Reader

```text
Document + blocks
  -> ReaderTokenizer (Unicode words, UTF-16 offsets, per block)
  -> SentenceSegmenter (sentence containing the tapped token)
  -> DictionaryRepository.lookup(surface form)
  -> LocalLookupResult(candidates, uncertainty)
  -> LookupDisplayReady (immutable payload, sessionId, readerGeneration)
  -> ReaderScreen actually lays out the popover/full card
  -> viewModel.acknowledgeDisplayedLookup(sessionId, displayVersion)
  -> serialized LookupRecorder -> UserRepository (one event per session)
```

The acknowledgment is sent only when the active Reader has laid out at least the
first candidate row of the matching popover/full card and its effective bounds after
all ancestor clipping have a positive-area intersection with the active Reader
viewport. A merely attached window, a clipped-off card or a
callback from an outgoing Reader lifetime is not sufficient. The payload includes a
Reader lifetime/route token and the full ordered candidate snapshot (key, rank,
lexeme/sense/form UID, lemma, POS, gloss, dictionary version), not only a digest of
selected fields.

A single serialized `LookupRecorder` receives visibility acknowledgements and
focus-close/change events in arrival order. At admission it verifies the active
Reader lifetime/route, display version, visible candidate count and frozen candidate
snapshot. If a close/change is admitted first, no row is written; if the visibility
acknowledgement is admitted first, the transaction consumes the frozen payload and
commits under the same UUID even if the card closes/rotates immediately afterward.
The write transaction does not re-check a later focus; it only verifies that the
frozen payload matches the reserved display hash. Retries compare the full display
payload/hash, never the mutable promoted resolution.

- Each paragraph/block is rendered as one `Text` so hit testing uses the real
  `TextLayoutResult`; focus/highlighter are drawn without changing text metrics.
- `ReaderTokenizer` is a new INT0 word tokenizer derived from the same Unicode
  word-boundary rules used by the PoC; it does not import the VG2 module and emits
  no token-ID schema. Tokens carry block-local UTF-16 start/end and surface text.
  A shared `SpanishNormalizer` (NFC + locale-stable lowercase) produces the
  dictionary key; the PoC 04 lowercase-only `ReaderToken.key` is not reused.
- Tap hit testing and popover/card interaction are adapted from PoC 04 (`56f2b17`).
  Single Tap selects a token and requests a local result; Double Tap on the same
  token within the system window opens the full card without a second lookup.
- A new focus increments a request generation. Late results are dropped. The
  ViewModel retains the current `lookupSessionId` across recomposition/rotation.
- Long Press expression selection is not implemented: there is no approved
  expression detector in INT0. The UI will not fake a phrase lookup. This is a
  documented divergence, not a hidden UI hack.
- PoC 04's concrete `StubLanguageCore` dependency is replaced by a `LanguageCore`
  interface backed by the local dictionary repository. TalkBack word-level
  activation is not claimed in INT0; paragraph-level reading and the visible
  focus/card controls remain accessible.
- Reading progress is saved as `DocumentAnchor(blockId, offsetInBlockUtf16,
  contentHash, documentModelVersion, blocksRevision)` with a content-hash/version
  snapshot. Scroll updates are debounced and carry a Reader lifetime + activity
  sequence captured before debounce; import/recomposition/passive fallback do not
  create progress or history events. Invalid/stale anchors return a transient safe
  position without overwriting the saved row.

### 3.4 Local dictionary

```text
assets/int0-dictionary-v1.db
  -> copy to filesDir/dictionary/int0-dictionary-v1.db (SHA-256 checked)
  -> SQLiteDatabase OPEN_READONLY
  -> DictionaryRepository.lookup(form, allowFolded=false)
```

- Read-only dictionary DB is versioned and separate from the User DB.
- Lookup uses exact normalized form, direct lemma and expressions; folded fallback
  is opt-in for diagnostics only, never a silent confident result.
- Candidate count 0 -> `Missing` local state; 1 -> `Resolved`; >1 -> `Ambiguous`
  with candidates shown. No hardcoded confident translation.
- The fixture generator and the Reader use the same versioned tokenizer and
  accent-preserving NFC normalizer. Candidates are deduplicated by versioned
  lexical identity before counting, but distinct senses remain separate candidates.
- The fixture is a small, hand-authored CC0 package. The INT0 sample text is:
  `El niño comió una manzana en el mercado. El vino estaba frío. Ayer fui al banco.
  La guagua llegó tarde.` Expected local cases:
  - `comió` -> one `comer` candidate (resolved inflection);
  - `vino` -> `venir` preterite form + `vino` noun “wine” (ambiguous);
  - `fui` -> `ser` + `ir` forms (ambiguous);
  - `banco` -> noun senses “bank (financial institution)” and “bench (seat)”
    (ambiguous; no invented verb/form candidate unless the fixture explicitly has it);
  - `guagua` -> missing from the positive fixture; it exists only in a separate
    negative-test fixture and must produce the explicit missing state.
  The positive fixture also includes `ventana` (window) as an entry outside this
  sample to verify there is no sample-specific lookup path. It is not evidence of full
  language coverage. The 2.16 GB PoC 02 database is not copied or distributed.
- A missing word shows a clear “not in the limited dictionary” state and the
  explicit AI action; it is never replaced by a fabricated local gloss.

### 3.5 User DB

The separate app-private SQLite DB owns documents, blocks, progress, lexical
identity, lookup events, candidates and saved-word statuses. It is not the
dictionary DB and not the LLM cache. The detailed contract is in
[USER-DB-CONTRACT.md](USER-DB-CONTRACT.md).

Key invariants:

- a successful local result creates at most one `LookupEvent` per focus session;
- card expansion/recomposition/rotation reuse the session and do not duplicate;
- failed lookup, import, scroll, preprocessing and LLM errors create no event;
- ambiguous results are stored as `AMBIGUOUS` with candidate snapshots, not as a
  confident lexical unit;
- reading progress is keyed by stable block ID, never by paragraph index alone;
- deleting/updating a document cannot silently reassign history to different text;
- no destructive database fallback; migrations are explicit and tested.

### 3.6 DeepSeek

```text
Settings: user enters API key -> AndroidKeystoreSecretStore (noBackupFilesDir)
Reader full card: “Clarify with AI” -> SecureLlmSession.clarifyWord(...)
                  “Translate sentence” -> SecureLlmSession.translateSentence(...)
```

- One fixed connection: id `deepseek`, provider `DEEPSEEK`, HTTPS
  `https://api.deepseek.com`, model `deepseek-flash`, `thinkingMode=DISABLED`,
  30 s timeout, `maxRetries=0`, `maxOutputTokens=4096`, max response 512 KiB,
  prompt version from 05D. Clarify payload: `form` = selected surface form (max
  200 UTF-16 units); `sentence` = exact sentence containing the token from the
  shared segmenter (max 2,000 UTF-16 units; reject longer before HTTP); fixed
  `targetLanguage=en` and `explanationLanguage=en`; and
  `previousMeaning` only on an explicit “Clarify again” after a prior successful
  clarification in the same card session (max 500; otherwise null). Sentence
  translation payload: sentence (max 2,000) and fixed `targetLanguage=en`. No
  document title/author/history or block context is sent. Oversized token/sentence/
  previousMeaning is rejected before HTTP; no silent clipping or truncation. Mock
  tests assert the exact JSON body, including `form` and `sentence`, and boundary
  cases at 2,000/2,001 units; the 05D 4,000-unit allowance is not used.
- Key is entered in the app; no macOS Keychain import, no key in DataStore/DB/logs.
- No request on import, library open, reader open, word tap, or card expansion.
- `LlmService` enforces on-demand origin, single-flight duplicate suppression and a
  short in-memory cache. LLM results are not `LookupEvent`s and are not saved into
  the User DB in INT0.
- Mock HTTP tests cover exact payloads, explicit action only, missing/revoked key,
  timeout, cancellation, HTTP error, stale-result rejection and duplicate
  suppression. Closing the card/screen or deleting the key cancels in-flight work.
  No live paid call is required in B/C.
- States: `NOT_CONFIGURED`, `LOADING`, `ERROR`, `SUCCESS`; errors are user-visible
  and do not alter history.
- Visual grammar and learning-text generation remain callable in the 05D library
  for regression compatibility but are not exposed in the INT0 UI.

## 4. Persistence and identity summary

| Concept | Identity / rule |
|---|---|
| `Document` | random stable `documentId` + exact-text `contentHash` for duplicate detection |
| `DocumentBlock` | Document Model stable `blockId`; ordinal, exact source/document UTF-16 ranges and text hash; insert-only |
| `DocumentAnchor` | `blockId + offsetInBlockUtf16 + contentHash + documentModelVersion + blocksRevision` |
| `ReadingProgress` | one row per document; last valid anchor and progress permille |
| `LexicalUnit` | deterministic identity key from dictionary version + lexeme/sense or expression |
| Occurrence | `documentId + blockId + start/end UTF-16 + surface form + block text hash` |
| `LookupEvent` | one per focus `lookupSessionId`; immutable display snapshot; successful local result only |
| `SavedWord` | unique lexical unit; status AUTO_TRACKED / PINNED / KNOWN |
| LLM cache | memory only; never user history |

## 5. Threading, cancellation and errors

- All SQLite/dictionary/file work runs on `Dispatchers.IO`; UI state is on `Main`.
- Reader lookup uses a monotonically increasing generation; a result is applied only
  if its token/session and generation still match.
- Import and User DB writes are transactional and idempotent by stable keys.
- LLM requests are children of the screen scope and the secure session generation;
  closing the card/screen cancels or ignores stale work.
- Offline failures are explicit states; they never hide local dictionary results.
- No background LLM prefetch or preprocessing in INT0.

## 6. UI and Terra Bento

- Compose Material 3 with a single light theme, tokens centralized in `TerraBentoTheme`.
- Manrope/Literata are the approved target families, but INT0 uses system
  Serif/Sans placeholders until font files and licences are approved; this is
  recorded as a known limitation, not a silent substitution.
- Library uses the 2-tile Bento action row (Paste/TXT only), Continue card and flat
  text lists. Reader keeps a near-paper page, 24 dp margins, focus/highlighter colors
  from the design system and no reflow.
- Text is English UI by default; Spanish content preserves accents and punctuation.
- No dark theme, covers, decorative images or extra screens.

## 7. Test strategy

| Layer | Tests |
|---|---|
| JVM/core | decoder/import, tokenizer offsets, normalization, dictionary fixture lookup, identity keys, session/dedupe rules, anchor validation |
| Android/Robolectric or instrumentation | SQLite schema/constraints, migrations, import transaction, progress upsert, event idempotence, ambiguity, deletion/soft-delete |
| Compose instrumentation | paste/TXT import, library restart, tap/double-tap, no reflow, stale response, card expansion without duplicate event, history screen |
| LLM | mock HTTP only; no live calls by default; key absent/loading/error/success; no automatic invocation |
| Device | S25 Plus manual checklist; emulator results are not device PASS |

The exact split between JVM/Robolectric and instrumentation will be fixed in B
after the build skeleton is verified. No test is counted as passed before it runs.

Evidence gates:
- **B:** offline paste/TXT -> Library -> Reader -> local lookup -> history ->
  force-stop/relaunch on the emulator; concurrent import; dictionary replacement;
  stale-before-display vs close-after-display; cached repeat; promotion/status
  preservation; API 26 SQLite initialization.
- **C:** mock HTTP only: exact per-action payloads, missing/revoked key, timeout,
  cancellation on focus loss/key deletion, zero automatic calls, zero retries for
  the fixed profile, stale-result rejection.
- **D:** JVM/Android/Compose regressions, APK SHA-256, packaged-asset inspection
  proving no Kaikki/Doozan/2.16 GB DB, and a separate physical S25 Plus result
  (currently TXT-only PARTIAL) or a documented device state. Emulator results are
  never called device PASS.

## 8. Build and packaging

- Gradle wrapper 9.8.0, AGP 9.4.1, Kotlin 2.4.20, JDK 21, compile/target/min 37/36/26.
- Compose BOM 2026.09.00, Material 3, activity-compose, lifecycle, navigation-compose.
- Room is not used initially; raw `SQLiteOpenHelper` is chosen to keep explicit SQL,
  migrations and tests visible without a codegen dependency. This is a deliberate
  deviation from the “preferably Room/SQLite” preference, justified by reviewability
  and offline build constraints; it can be replaced by Room later without changing
  the contract.
- APK artifacts are local, ignored and reported with path/SHA-256; never committed.
- Release signing is not part of INT0; debug APK is the installable diagnostic build.

## 9. Scope exclusions and honest limitations

- No contextual NLP, lemma disambiguation, MWE detection or long-press expression.
- No full dictionary; only a limited CC0 fixture. A tap outside its coverage yields
  an explicit missing state.
- No TTS, Markdown, EPUB, URL, Visual Grammar, sentence mode, generation, full
  Vocabulary, decay, stats, backup/restore, cloud sync or release signing.
- No physical S25 Plus claim until the device is actually available and the manual
  checklist is executed.
- Visual Grammar v2 remains an isolated PoC 05 prototype; it is not imported or
  referenced by INT0 code.

## 10. Checkpoint A acceptance

A is ready when the independent reviewer has checked:

1. module boundaries and dependency direction;
2. User DB identity, event qualification, dedupe, ambiguity and migration rules;
3. no data-loss path on re-import/restart/schema update;
4. provenance/licences and the decision not to ship the 2.16 GB DB;
5. scope honesty: no fake NLP, VG2 or TTS;
6. a feasible build/test plan for B–D.
