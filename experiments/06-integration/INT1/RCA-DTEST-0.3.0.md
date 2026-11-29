# INT1 0.3.0 — physical D-test RCA

**Device status:** **DEVICE TESTED — PARTIAL** (Samsung Galaxy S25 Plus, owner).
**INT1:** not closed as Engineering Validation Complete.
**Scope:** root-cause analysis and minimal fix plan only. No new APK, no WSD
algorithm change, no PoC 02 change.

## Confirmed in the physical report

- `Mateo vino después de desayunar.` → local `venir / VERB / to come` (DeepSeek
  not involved).
- `mujer`, `música`, `parque`, `juntos` in the checked sentences → expected main
  values.
- popover, Word Card and reading-position restore work.

Not separately confirmed in the report: `Bebimos vino tinto`, `Su mujer…`,
`La música escribió…`, History content, highlight, `/videos/`, physical offline
preflight. These remain open until the owner reports them.

## P1 — History write regression

### Observed

`History write failed: resolved result must have one candidate` appears over the
Reader for successful local Resolved results.

### Root cause

The 0.3.0 card model intentionally returns a main value **plus alternatives**:

- `WordAnalysis.Resolved` now carries `alternatives`;
- `ReaderController.toLookupResult` puts the main and alternatives into
  `LocalLookupResult.candidates` while setting `resolvedPrimary = true`;
- `ReaderController.toAcknowledgement` maps **all** those candidates into
  `LookupAcknowledgement` and sets `displayResolution = RESOLVED`;
- `UserRepository.recordDisplayedLookup` still enforces the old v1 contract:
  `require(ack.candidates.size == 1) { "resolved result must have one candidate" }`;
- the SQLite schema/triggers also require `candidate_count = 1` for a RESOLVED
  display and use the single display candidate as the direct lexical unit.

So the failure is a real contract mismatch, not a transient DB error. The first
`require` throws before insert; even bypassing it would hit the schema CHECK and
`single()` on the direct unit. This is confirmed by code and schema, not assumed
from the message.

### Why the banner stays

`ReaderController.admit` catches the exception and assigns
`error = "History write failed: …"`. `error` is only cleared by the explicit
`clearError()` API; there is no success-path clear and no dismiss action in the
Reader error banner. A later successful lookup therefore does not remove the old
warning. The warning is a symptom; hiding it would not fix the contract.

### Minimal compatible fix plan

1. Keep the main+alternatives model in the **card** (`LookupUi.Success` and
   `More`), but build the History acknowledgement from the **primary candidate
   only** for a `resolvedPrimary` result:
   - one `LookupEvent` candidate;
   - `displayResolution = RESOLVED`;
   - `display_lexical_unit_id`/`lexical_unit_id` = primary unit;
   - one `SavedWord`;
   - alternatives remain card-only, not persisted in History (v1 contract).
2. Do not change the v1 schema or migrate the User DB for this minimal fix. A
   future requirement to persist alternatives in History would need a separate
   contract/schema change and migration, not a silent widening of the current
   `RESOLVED` rule.
3. Clear only a stale `History write failed` error after a subsequent successful
   history write (or add an explicit dismiss action). Preserve unrelated
   Reader/progress/LLM errors.
4. Tests:
   - resolved main+alternatives writes exactly one event, one candidate and one
     SavedWord; History shows the primary;
   - repeat/rotation/retry with the same session inserts no duplicate;
   - old v1 events remain readable;
   - no `lookup_candidates` row for card-only alternatives.

## P1 — inconsistent learning highlight

### Observed

Some viewed words are highlighted, some are not.

### Root cause

`UserRepository.highlights(documentId)` selects only:

```sql
display_committed = 1 AND resolution = 'RESOLVED'
```

`ReaderController.refreshHighlights()` runs only after a successful
`recordDisplayedLookup`. Therefore:

- a single-candidate Resolved event (or a user-selected Ambiguous event) commits
  and can highlight;
- a new Resolved **main+alternatives** event fails the History contract above,
  so it has no event and no highlight;
- an unresolved Ambiguous result has no event and is not highlighted **by
  design** (no chosen meaning);
- repeated lookups create new sessions/events; after a successful write the same
  range can appear more than once in the highlight list, but drawing the same
  range repeatedly does not create a new learning state;
- after restart, highlights are reloaded from committed events; events that
  failed to write are absent.

The likely explanation for “some words highlighted” is the History failure for
multi-candidate Resolved, but this is not accepted as proven until the History
fix is tested with the highlight queries. No UI-only highlight should be added.

### Minimal fix plan

- After the History primary-only fix, verify a Resolved main+alternatives event
  and its range appear in `highlights`.
- Test: Ambiguous without selection → no highlight; user-selected Ambiguous →
  highlight; repeat → no duplicate learning state; restart → reload from DB.
- If duplicate ranges are undesirable, deduplicate committed occurrences by
  `(block_id, start, end)` in the repository/controller; do not hide the event.

## P2 — `videos` dictionary fallback

### Observed

`video` finds meanings; `videos` shows the old CC0-fixture message.

### Root cause

- The English pack contains `video` rows (video camera, video, VCR, video rental
  shop).
- The pack does **not** contain the exact form `videos` (confirmed by the TSV).
- PoC 02 source **does** contain `videos` forms with lemma `video`.
- `DelimitedLanguagePack` looks up exact/folded surface forms only; there is no
  source-backed form→lemma/inflection fallback.
- The “limited CC0 dictionary fixture” text is a hardcoded `LookupUi.Missing`
  message in the full card. It is not evidence that the Reader switched to the
  old `DictionaryLookup`: `AppContainer` only falls back to that fixture when
  the English core is absent.

So this is a missing inflected surface form, not a fabricated lemma problem. Do
not strip `-s` blindly or invent a lemma.

### Minimal systemic fix options (not implemented now)

1. Add a source-backed form→lemma relation to the English pack from the PoC 02
   `forms`/`form_lexemes` data, and let the pack return candidates for the
   mapped lemma/POS while preserving the actual surface form and provenance.
   This is real data, not an invented lemma.
2. Or include inflected forms of selected lemmas in the pack; measure pack size
   and coverage first.
3. Correct the `LookupUi.Missing` copy to say the form is absent from the local
   English pack, not the CC0 fixture; keep it Missing until the source-backed
   mapping exists.

Recommended minimal order: source-backed form index + copy fix, with tests for
`videos`/`video`, no lemma invention.

## P2 — physical offline DeepSeek

### Observed

`Talking to DeepSeek…` → `Cannot reach DeepSeek`.

### Code-path facts

- `ReaderController.startAi` runs `llm.preflightError()` before setting
  `AiUi.Loading`.
- `preflightError()` returns non-null only when
  `NetworkStatus.hasValidatedInternet` is false; then the error is shown before
  Loading.
- The observed `Talking to DeepSeek…` therefore means the preflight reported a
  validated internet path (or the tested APK lacked the preflight).
- `Cannot reach DeepSeek` is `LlmError.Network` with a detail other than
  `"no internet connection"`; it is raised after the request path, not by the
  offline preflight.
- An actual HTTP request is therefore **strongly implied**, but not proven
  without the physical log. A validated Wi-Fi/cellular network can still fail
  DNS/route/API reachability, which produces exactly this error.
- The emulator’s true no-network test passed; that does not prove the physical
  network state.

### Missing evidence

The physical report did not include logcat. Required for closure:

```text
ReaderHuiderDeepSeek: explicit AI preflight available=… validated=… wifi=… cellular=…
ReaderHuiderDeepSeek: DeepSeek network diagnostic: …
```

plus the device Wi-Fi/mobile-data state. Without it, do not claim “Wi-Fi was the
cause” or “no HTTP was sent.”

### Minimal plan

- Add/keep a preflight snapshot and an explicit HTTP-attempt/failure log in the
  next build; expose distinct user states:
  - `Offline — request not sent` when preflight says no validated network;
  - `Online but DeepSeek unreachable` when a request path failed.
- Re-test with airplane mode **and Wi-Fi explicitly off**, then with a validated
  network that cannot reach the API to verify the separate error.
- No endpoint probe should be added as a hidden HTTP request; that would itself
  be a network action.

## Known WSD inputs for PoC 07

Do not fix these with INT1 word rules. Add them to the PoC 07 known-error set and
exclude them from the independent holdout:

| Case | Observed | Category |
|---|---|---|
| `un viaje en tren` | train / extravagance; expected train | semantic ambiguity / sense ranking |
| `su amiga` | friend / penis / amigue / amigx / cam; expected female friend/friend | candidate contamination, duplicate/regional/vulgar senses |
| `pantalla` | screen / display screen / hand fan / lampshade / earring | semantic ambiguity / technical senses |
| `etiqueta` | label / tag / tag / price tag | duplicate glosses / sense ranking |
| `video` | video camera / video / VCR / video rental shop | sense ordering / candidate set |

These are research inputs, not a reason to add private rules to
`ContextualSenseSelector`. PoC 07 remains separate and must use human-reviewed
independent gold before claiming accuracy.
