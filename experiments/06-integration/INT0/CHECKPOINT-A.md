# Checkpoint A — Architecture and User DB Contract

**Status:** PASS — independent Codex review R9 (2026-11-28); B may start.
**Date:** 2026-11-28
**Branch:** `task/integration-00-vertical-slice`
**Base:** `00d11dc6e50e2b94fc7f050b478f6065ec1f32ab`
**Implementation:** none yet; no database tables, app code or APK.

## A.1 Deliverables

- [README.md](README.md) — scope, checkpoints, rules.
- [ARCHITECTURE.md](ARCHITECTURE.md) — module graph, flows, UI, dictionary,
  User DB, LLM, threading, tests, build and exclusions.
- [USER-DB-CONTRACT.md](USER-DB-CONTRACT.md) — identities, event qualification,
  dedupe, ambiguity, progress, schema DDL, migrations and required tests.
- [PROVENANCE.md](PROVENANCE.md) — source SHAs, reuse decisions, licence register,
  dictionary fixture provenance.

## A.2 Decisions proposed for approval

1. **Four Gradle modules, one APK:** `:app`, `:core`, `:llm`, `:secure`. `:core`
   owns Document Model, dictionary and User DB; `:llm` and `:secure` are adapted
   from PoC 05D/05E. No mass merge, no Compose dependency in `:core`.
2. **Raw SQLiteOpenHelper for User DB** rather than Room. Reason: explicit SQL,
   explicit migrations, no codegen dependency in the offline build; the contract
   remains portable to Room later. The preference is Room/SQLite; this is SQLite.
3. **Document identity:** random `documentId` + exact-text `contentHash` for
   duplicate detection. Re-importing identical decoded text opens the existing
   document and preserves progress/history.
4. **Lexical identity:** dictionary version + lexeme UID + sense UID, or expression
   UID; surface form is stored on the occurrence, not used as the lexical ID.
   Ambiguous results store candidates and no confident lexical unit.
5. **Event identity:** one `lookupSessionId` per focus. One event per successful
   session; Double Tap/card expansion/recomposition/rotation reuse the session.
   Failed/missing/import/scroll/LLM operations never insert an event.
6. **Reading anchor:** block ID + offset + content hash + document model version
   + blocks revision. Any version mismatch rebases to block start; an invalid
   offset is a transient safe position and is never written.
7. **Dictionary:** small original CC0 fixture only. The 2.16 GB Kaikki/Doozan
   derivative DB and raw data are not distributed; no hardcoded confident glosses.
8. **NLP/Visual Grammar/TTS:** excluded. No long-press phrase detector, no VG2
   source/UI, no TTS. These are documented limitations, not hidden stubs.
9. **DeepSeek:** one fixed profile, key only via Android UI/Keystore, explicit
   actions only. LLM results are not user history in INT0.
10. **Physical device:** S25 Plus manual checklist in D; emulator results will not
    be reported as device PASS.

## A.3 Questions the reviewer must answer

- Does the User DB contract prevent loss/misattribution of history on re-import,
  restart, rotation, stale responses, card expansion and schema update?
- Is the lexical identity sufficiently conservative for ambiguity, homonyms,
  inflected forms, expressions and dictionary updates?
- Is one event per session the right dedupe boundary, or can it lose legitimate
  repeated lookups / create duplicates?
- Are the anchor fallback rules safe when content changes?
- Are migrations and foreign keys implementable on Android SQLite with the stated
  test strategy?
- Does the architecture preserve one Document Model and avoid a second tokenizer/
  model fork?
- Is any excluded feature actually required by the INT0 acceptance criteria?
- Is the provenance/licence plan for the dictionary fixture and copied PoC code
  sufficient?

## A.4 R1 review revisions

Independent review R1 (`REVIEW-INT0-A-R1`) returned **CHANGES REQUESTED** with
three HIGH, four MEDIUM findings. The contract/architecture were revised without
implementation:

- anchors now carry document model/blocks revision; blocks are immutable; changed
  versions rebase to block start; `FALLBACK` is transient and never overwrites the
  saved anchor; progress/block FKs are `RESTRICT`;
- lookup events require a UI display acknowledgement, are serialized with focus
  changes and use a strict session-id insert/verify path instead of
  `INSERT OR IGNORE`; missing/failed/stale/LLM/ready-but-not-shown results create
  no row;
- direct resolution and explicit candidate selection are distinct states; selected
  candidates must belong to the event and dictionary version; SavedWord promotion
  preserves PINNED/KNOWN; lexical FK is `RESTRICT`;
- persistence now stores source text, model/blocks revisions, block hashes and
  event block hashes; token ranges must slice exactly to the surface; sentence
  clipping is at code-point boundaries and capped in UTF-16 units by the app;
- identical active content uses open-existing only, enforced by a unique partial
  index and concurrent-import transaction; LF/CRLF are distinct; progress writes
  are generation-ordered;
- SQLite helper config (FK/WAL), API-26-safe SQL, upgrade transaction/rollback,
  seeded v1 fixture and migration tests are specified;
- dictionary sample/ambiguity/missing cases and DeepSeek profile/context/retry
  policy are pinned; provenance points at the exact INT0 base blob SHA.

## A.5 R2 review revisions

R2 returned **CHANGES REQUESTED** with two HIGH and five MEDIUM findings. The A
documents were revised:

- lookup recording uses a serialized display acknowledgement and a frozen display
  payload; retries compare the display hash, not the promoted resolution;
- the DDL freezes display state, requires a non-null source for resolved rows,
  adds candidate membership/version triggers and derives promotion from the
  persisted candidate;
- anchors carry model/blocks revisions; changed versions rebase to block start;
  `FALLBACK`/invalid offsets are transient and never overwrite the saved anchor;
- source ranges, block/event hashes and token-preserving context clipping are
  specified;
- active content has a unique partial index and concurrent import returns the
  committed existing ID; progress is ordered by lifetime/activity sequence;
- v1 migrations are additive; destructive rebuild is a dedicated pre-open
  migration; API 26 and seeded-fixture tests are required;
- dictionary cases and the fixed DeepSeek payload/retry/cancellation policy are
  pinned; packaged-asset inspection and separate S25 Plus status are D gates.

## A.6 R3 review revisions

R3 returned **CHANGES REQUESTED** with two HIGH and four MEDIUM findings. The A
documents were revised again:

- visibility requires a laid-out candidate row intersecting the active Reader
  viewport plus a Reader lifetime/route token; the full candidate snapshot
  (including gloss/rank) is frozen and hashed; the write transaction consumes the
  frozen payload without rechecking later focus;
- candidate insert triggers bind event/candidate/lexical-unit dictionary versions;
  candidate snapshots are immutable, only one promotion is allowed, and direct
  candidate count/identity is validated transactionally;
- progress allocates every new Reader lifetime above the persisted ordinal and can
  save a fresh position after relaunch; anchors validate bounds, surrogate
  boundaries and the full version tuple before save;
- one canonical hash byte format and deterministic token-preserving clipping are
  specified; source ranges are stored; hash/source-range vectors are required;
- WAL is enabled before first open, FKs in `onConfigure`, downgrade throws, and a
  destructive rebuild uses a WAL-consistent pre-open backup;
- `guagua` is negative-fixture-only; DeepSeek `previousMeaning`, fixed languages
  and reject-on-oversize behavior are pinned.

## A.7 R4 review revisions

R4 returned **CHANGES REQUESTED** with two HIGH and three MEDIUM findings. The A
documents were revised:

- display payload digest excludes Reader lifetime/layout so rotation cannot change
  it; candidate snapshots include unit/UPOS/form UID; visibility uses effective
  laid-out bounds and an admitted reservation cannot be replaced;
- `display_committed` finalization, candidate insert/delete/update triggers and
  immutable lexical-unit triggers prevent zero/extra candidates, late append,
  replacement and version rewrites; the insert transaction order is explicit;
- one canonicalHash representation (single SHA-256, no outer hash) and one
  code-point clipping rule are defined, with vectors;
- WAL-before-first-open, FK `onConfigure`, immediate downgrade throw and backup
  before `BEGIN IMMEDIATE` are aligned;
- Clarify `sentence` source/limit and exact mock expectation are pinned.

## A.8 R5 review revisions

R5 returned **CHANGES REQUESTED** with two HIGH and three MEDIUM findings. The A
documents were revised:

- §2.6 is the sole display digest definition; lifetime/route/generation/layout are
  excluded; visibility requires positive clipped intersection with the Reader
  viewport; candidate unit/UPOS/form UID are included;
- events must be inserted uncommitted; SQL finalization verifies candidate count,
  unit/version, display hash/session immutability; committed inserts, zero/extra
  candidates, late append/delete/replace, lexical version rewrites and second
  promotion are rejected;
- block/occurrence hashes are single `canonicalHash` values; clipping is maximal
  left-first with no backfill and a 3,999-unit boundary vector;
- backup copy is verified (SHA-256 + integrity) before `BEGIN IMMEDIATE`; the seeded
  v1 fixture is a B deadline;
- Clarify `sentence` field/source/2,000-unit limit and exact mock boundary cases are
  pinned.

## A.9 R6 review revisions

R6 returned **CHANGES REQUESTED** with four MEDIUM findings (no HIGH):

- architecture/DB visibility now both require positive clipped intersection;
  the write consumes the admitted reservation and explicitly finalizes, without
  re-checking focus/generation;
- candidate ranks are unique per event, making digest order deterministic;
- clipping uses a fixed 4000-unit window with no transfer/backfill and inward
  code-point clipping; 3,999-unit and `2500×a + vino + 1497×b` vectors are frozen;
- backup verification compares the copy SHA-256 to the checkpointed source digest
  before `BEGIN IMMEDIATE`; failed digest/integrity aborts.

## A.10 R7 review revisions

R7 found one MEDIUM: the clipping window could truncate a 3,500-unit token. The
algorithm now constrains the window to both token boundaries before code-point
snapping and context trimming; 3,500/4,000-unit tokens are preserved, 4,001-unit
tokens are rejected. The existing clipping vectors remain frozen.

## A.11 R8 review revisions

R7 found the 3,500-unit token truncation. R8 found that the revised algorithm
regressed the frozen right-edge/supplementary vectors and left the equal-side trim
undefined. The algorithm now fills a 4000-unit window, keeps both token boundaries,
snaps the start backward and the end inward at code-point boundaries, trims
non-token context left-first on ties, and does not backfill. Frozen vectors: `[1,4001)` and `[1,4000)`, 3,500/4,000-unit
tokens preserved, 4,001 rejected.

## A.12 Gate

No B implementation starts until this checkpoint is reviewed and any HIGH/MEDIUM
data-loss/identity finding is fixed. Local commits are allowed; no push/merge.
