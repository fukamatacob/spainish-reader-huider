# INT0 User DB Contract — Checkpoint A

**Historical status:** PROPOSED at Checkpoint A. See [Alpha User DB v5](#alpha-user-db-v5)
for the accepted History slice.
**Scope:** the minimum real user database required by Integration 0; full encounter
decay/vocabulary is explicitly out of scope.
**Store:** app-private SQLite via `SQLiteOpenHelper`, versioned separately from the
read-only dictionary asset.

## 1. Goals and non-goals

Goals:

- persist documents and their exact blocks across process death/restart;
- persist a valid reading anchor and progress without applying stale offsets;
- persist successful local dictionary lookups with a stable lexical identity and
  concrete text occurrence;
- keep ambiguous results ambiguous (no invented confident lemma/sense);
- make recording idempotent under recomposition, rotation, card expansion and retry;
- support explicit SavedWord statuses without implementing the full learning model;
- make future encounter/decay and dictionary-version migration possible without
  rewriting history;
- make migrations explicit, testable and non-destructive.

Non-goals in INT0:

- qualified Encounter detection/decay, highlight intensity, statistics;
- full Vocabulary filters, SRS, backup/export, cloud sync;
- contextual NLP/lemma disambiguation or expression detection;
- persisting LLM answers or LLM cache as user history;
- document editing/merge.

## 2. Identity rules

### 2.1 Document identity

- `documents.id` is a random UUID string generated on import. It identifies a
  user document instance, never a content hash and never a SQLite rowid.
- `documents.content_hash = canonicalHash("int0-doc-v1", [modelRevision,
  blocksRevision, sourceText])` using the single byte format in §2.6, with the
  exact decoded source text (BOM removed, line endings preserved; LF and CRLF are
  deliberately different). It is a duplicate-detection key, not a primary key.
  The same text imported with
  a different importer/model revision gets a different hash and remains a separate
  document until a deliberate mapping is implemented.
- On import, if an active document has the same `content_hash`, INT0 **opens the
  existing document**. Creating a copy is not implemented in INT0. A unique
  partial index on `content_hash WHERE deleted_at IS NULL` enforces this under a
  concurrent import; the losing transaction selects and returns the existing ID.
- A future soft-deleted match is not an active duplicate; INT0 may create a new
  active document. Physical purge is not implemented.
- `document_blocks.block_id` comes from the shared Document Model and is stable for
  the same imported text. It is not a paragraph index and not a rowid.
- Persisted blocks are immutable in v1. `documents.document_model_version` and
  `documents.blocks_revision` are stored and copied into each progress row. An
  anchor is valid only when `content_hash`, model version and blocks revision all
  match. INT0 does not edit documents in place; a future edit creates a new
  document/content version and must not silently apply old anchors/history.

### 2.2 Reading anchor and progress

`DocumentAnchor` is a value, not a table row:

```text
DocumentAnchor(
  blockId: String,
  offsetInBlockUtf16: Int,
  contentHash: String,
  documentModelVersion: String,
  blocksRevision: Int,
)
```

`ReadingProgress` is one row per document:

- `anchor_block_id` and `anchor_offset_utf16` are the last valid position;
- `content_hash`, `document_model_version` and `blocks_revision` are the document
  content version when the anchor was saved;
- `progress_permille` is derived from the document content offset, 0..1000;
- `anchor_status` stores only `VALID` or `REBASED`. `FALLBACK` is a transient
  restore result returned to the UI; it never overwrites the saved anchor row.

Restore algorithm:

1. If `content_hash`, model version and blocks revision all match and the block
   exists, validate the offset is within `block.text.length` and on a UTF-16 code
   point boundary, then apply it and mark `VALID`.
2. If the version differs but the block ID exists, use that block at offset 0 and
   mark `REBASED`. Do not apply an old offset to changed text.
3. If the block ID is missing, return a transient `FALLBACK` using the first
   non-empty block at offset 0. Do not write a new progress row; the saved anchor
   remains intact for diagnostics and potential future remapping.
4. If the version matches but the saved offset is negative, beyond
   `block.text.length`, or splits a UTF-16 surrogate pair, return a transient
   `SAFE_POSITION` at that block’s start and do not overwrite the saved row.
5. Never write progress on passive restoration. The next explicit reader activity
   (or a non-passive open decision) writes a new anchor.
6. The v1 `document_blocks` write path is insert-only. There is no block update or
   delete API; soft document deletion leaves blocks/progress/history intact.
7. `saveProgress` rejects before writing if the block does not belong to the
   document, the content hash/model/blocks revision tuple does not match, the offset
   is outside `0..block.text.length`, or the offset splits a UTF-16 surrogate pair.
   Invalid persisted anchors are only recovered as transient `SAFE_POSITION`; they
   are never rewritten as valid data.

Progress writes are debounced and occur on user reading activity (scroll, open,
pause/stop), never on import, recomposition, or LLM completion.

### 2.3 Lexical identity

A `LexicalUnit` is a stable dictionary identity, not merely a surface string:

- `unit_kind`: `LEXEME_SENSE`, `FORM_ONLY` or `EXPRESSION`;
- identity key (canonical, unique):

```text
v1|lexeme|<dictionaryVersion>|<lexemeUid>|<senseUid or ->
v1|form|<dictionaryVersion>|<formUid>
v1|expression|<dictionaryVersion>|<expressionUid>
```

`FORM_ONLY` uses the dictionary form UID, not normalized form + POS; this avoids
merging distinct unresolved analyses. `EXPRESSION` identity is defined now but
is dormant in INT0 because no expression detector is enabled. `FORM_ONLY` is
also dormant until a fixture candidate actually needs it.

- `id` is `lu-` + first 32 hex chars of SHA-256(identityKey); `identity_key` is
  stored in full and protected by a UNIQUE index.
- `lemma`, `normalized_lemma`, `pos`/`upos`, `dictionary_lexeme_uid`,
  `dictionary_sense_uid`, `dictionary_form_uid`, `dictionary_version`,
  `gloss_snapshot` and `display_form` are stored for display and audit.
- A surface form and a lemma are different things:
  - `surface_form` lives on the occurrence/event (e.g. `comió`), and
  `context_sentence` is a local history snapshot capped at 4000 UTF-16 units;
  - `lemma` lives on the lexical unit (e.g. `comer`);
  - `lookup_events` keeps the exact surface occurrence for history.
- Different dictionary versions produce different lexical units. This is
  conservative: history never silently merges senses across a dictionary update.
- An expression is a lexical unit with `unit_kind=EXPRESSION`; no expression is
  automatically inferred in INT0. Long-press expression detection is not enabled.
- If the dictionary returns no stable lexeme/sense, do not invent a lexical unit
  from a hardcoded translation.

### 2.4 Occurrence identity

A concrete text occurrence is identified by:

```text
occurrenceKey = canonicalHash("int0-occ-v1", [
  documentId, blockId, startUtf16, endUtf16,
  normalizedSurfaceForm, blockTextHash
])
```

It is stored on `lookup_events.occurrence_key`. It disambiguates repeated words
and survives process restart because block IDs and offsets are stable for the same
content version. If a block’s text changes, its `blockTextHash` changes and the old
occurrence key cannot silently refer to a different word.

`blockTextHash = canonicalHash("int0-block-v1", [block.text])`. It is
stored on `document_blocks`, copied into every `lookup_events` row and checked
again when a lookup is acknowledged. Before insert, the repository verifies that
the stored block text slices exactly to `surfaceForm` at `[startUtf16, endUtf16)`,
that both boundaries are valid UTF-16 code-point boundaries, and that the event’s
`block_text_hash` matches the current block.

### 2.6 Canonical hash encoding (single format)

All INT0 hashes use this byte format, not ad-hoc string concatenation:

```text
canonicalHash(domain, fields):
  bytes = UTF-8(domain) + 0x00
  for each field in order:
    if string:      0x01 + uint32_be(UTF-8 byte length) + UTF-8 bytes
    if nullable:    0x00 for null; otherwise 0x01 + uint32_be(length) + bytes
    if nonnegative integer: 0x01 + uint32_be(length) + ASCII decimal digits
  SHA-256(bytes)
```

- `contentHash = canonicalHash("int0-doc-v1", [documentModelVersion,
  blocksRevision, sourceText])`.
- `blockTextHash = canonicalHash("int0-block-v1", [block.text])`.
- `occurrenceKey = canonicalHash("int0-occ-v1", [documentId, blockId,
  startUtf16, endUtf16, normalizedSurfaceForm, blockTextHash])`.
- `displayPayloadHash = canonicalHash("int0-display-v1", [sessionId,
  documentId, blockId, blockTextHash, startUtf16, endUtf16, surfaceForm,
  normalizedForm, dictionaryVersion, displayResolution, candidateCount,
  ordered candidate fields])`.
  The digest deliberately excludes Reader lifetime/generation/layout bounds so a
  rotation/re-layout cannot create a new hash for the same admitted session.
  Ordered candidate fields are repeated in rank order: candidateKey, rank,
  lexemeUid?, senseUid?, formUid?, lexicalUnitId?, lemma, pos?, upos?, gloss?,
  dictionaryVersion.
- The exact vectors (UTF-8, CRLF/LF, `vino😀`, supplementary characters) are
  checked in tests in B; any change is a hash-version change.

`contextSentence` clipping is deterministic and token-preserving:

1. If the sentence is <=4000 UTF-16 units, keep it.
2. If the token alone is >4000 units, reject the lookup request.
3. Set `start = max(sentenceStart, tokenStart - 1000)` and
   `end = min(sentenceEnd, start + 4000)`.
4. If `end < tokenEnd`, set `end = tokenEnd`, then
   `start = max(sentenceStart, end - 4000)`.
5. If `start > tokenStart`, set `start = tokenStart`, then
   `end = min(sentenceEnd, start + 4000)`.
6. If `end - start < 4000`, move `start` left to
   `max(sentenceStart, end - 4000)`; this fills the window without moving the
   right edge past the sentence.
7. Snap `start` to the nearest code-point boundary at or before it; snap `end`
   inward to the nearest code-point boundary at or before it. If `end` becomes
   smaller than `tokenEnd`, extend it to `tokenEnd` (the token boundary is a valid
   code-point boundary). If the window exceeds 4000 units, trim non-token context
   from the side with more non-token units; on a tie trim the left side. Never trim
   inside the token. Do not backfill after this step.

Expected frozen vectors:
- `2500×a + "vino" + 1497×b`, token `[2500,2504)` -> `[1,4001)`, 4000 units;
- `4000×a + "😀" + "z"`, token `[1001,1005)` -> `[1,4000)`, 3999 units
  (inward code-point snap does not split the emoji);
- 3,500-unit token at `[1000,4500)` in a 5,500-unit sentence -> `[500,4500)`,
  full token preserved;
- 4,000-unit token -> exactly the token window;
- 4,001-unit token -> rejected.

The same algorithm is used for fixture generation, runtime and tests; expected
strings/offsets for all vectors are frozen in B.

`context_sentence` is the sentence containing the occurrence, clipped around the
token at Unicode code-point boundaries to at most 4000 UTF-16 code units. The
clipping keeps the complete token and as much left/right context as fits; if the
token itself exceeds 4000 UTF-16 units the lookup request is rejected rather than
silently truncating the token. SQLite `length()` counts characters, not UTF-16
units, so the UTF-16 cap is enforced in the repository/contract test, not only by a
SQL CHECK.

### 2.5 Persistence mapping from the shared Document Model

The persisted document is not a second Document Model. It stores the fields needed
to reconstruct the shared model without reparsing:

- `documents.source_text` = exact decoded source text after BOM removal, original
  line endings preserved.
- `documents.title`, `source_kind`, `source_name`, `encoding`, `had_bom`,
  `ambiguous_encoding`, `word_count`, `document_model_version`, `blocks_revision`.
- `document_blocks` = ordered exact block text, type, chapter index, ordinal,
  source start/end UTF-16, document start/end UTF-16 and `block_text_hash`; blocks
  are immutable/insert-only.
- `Document.content` is reconstructed by joining stored blocks with `\n\n` in
  ordinal order; no Markdown/importer reparse occurs on restore.
- The Reader model is rebuilt from stored blocks and a fresh local tokenization;
  tokenization never changes the stored text or offsets.
- `document_model_version` is the importer/model revision. A future importer change
  increments it and therefore produces a different content hash, preventing an old
  anchor from validating against a new block layout.

## 3. SQL schema (version 1)

The exact DDL will be checked in as `schemas/1.sql`. The contract is:

Connection pragmas are configured by the helper, not by `onCreate` SQL:
The helper enables WAL before its first open; `onConfigure` enables foreign keys;
`busy_timeout` is set on the connection. The schema DDL itself starts with tables.

```sql
CREATE TABLE documents (
    id TEXT PRIMARY KEY NOT NULL,
    title TEXT NOT NULL,
    source_kind TEXT NOT NULL CHECK (source_kind IN ('PASTE','TXT')),
    source_name TEXT,
    source_text TEXT NOT NULL,
    content_hash TEXT NOT NULL,
    document_model_version TEXT NOT NULL,
    blocks_revision INTEGER NOT NULL CHECK (blocks_revision >= 0),
    encoding TEXT NOT NULL,
    had_bom INTEGER NOT NULL CHECK (had_bom IN (0,1)),
    ambiguous_encoding INTEGER NOT NULL CHECK (ambiguous_encoding IN (0,1)),
    word_count INTEGER NOT NULL CHECK (word_count >= 0),
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    last_opened_at INTEGER,
    deleted_at INTEGER
);

CREATE UNIQUE INDEX uq_documents_active_content
    ON documents(content_hash) WHERE deleted_at IS NULL;
CREATE INDEX idx_documents_last_opened
    ON documents(last_opened_at DESC) WHERE deleted_at IS NULL;

CREATE TABLE document_blocks (
    document_id TEXT NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    block_id TEXT NOT NULL,
    ordinal INTEGER NOT NULL CHECK (ordinal >= 0),
    chapter_index INTEGER NOT NULL CHECK (chapter_index >= 0),
    block_type TEXT NOT NULL,
    text TEXT NOT NULL,
    block_text_hash TEXT NOT NULL,
    source_start_utf16 INTEGER NOT NULL CHECK (source_start_utf16 >= 0),
    source_end_utf16 INTEGER NOT NULL CHECK (source_end_utf16 >= source_start_utf16),
    document_start_utf16 INTEGER NOT NULL CHECK (document_start_utf16 >= 0),
    document_end_utf16 INTEGER NOT NULL
        CHECK (document_end_utf16 >= document_start_utf16),
    PRIMARY KEY (document_id, block_id),
    UNIQUE (document_id, ordinal)
);

CREATE INDEX idx_blocks_document_ordinal
    ON document_blocks(document_id, ordinal);

CREATE TABLE reading_progress (
    document_id TEXT PRIMARY KEY NOT NULL
        REFERENCES documents(id) ON DELETE RESTRICT,
    anchor_block_id TEXT NOT NULL,
    anchor_offset_utf16 INTEGER NOT NULL CHECK (anchor_offset_utf16 >= 0),
    content_hash TEXT NOT NULL,
    document_model_version TEXT NOT NULL,
    blocks_revision INTEGER NOT NULL CHECK (blocks_revision >= 0),
    reader_lifetime_ordinal INTEGER NOT NULL CHECK (reader_lifetime_ordinal >= 0),
    activity_seq INTEGER NOT NULL CHECK (activity_seq >= 0),
    progress_permille INTEGER NOT NULL CHECK (progress_permille BETWEEN 0 AND 1000),
    anchor_status TEXT NOT NULL
        CHECK (anchor_status IN ('VALID','REBASED')),
    updated_at INTEGER NOT NULL,
    FOREIGN KEY (document_id, anchor_block_id)
        REFERENCES document_blocks(document_id, block_id)
        ON DELETE RESTRICT
);

CREATE TABLE lexical_units (
    id TEXT PRIMARY KEY NOT NULL,
    identity_key TEXT NOT NULL UNIQUE,
    unit_kind TEXT NOT NULL
        CHECK (unit_kind IN ('LEXEME_SENSE','FORM_ONLY','EXPRESSION')),
    lemma TEXT NOT NULL,
    normalized_lemma TEXT NOT NULL,
    upos TEXT,
    pos TEXT,
    dictionary_lexeme_uid TEXT,
    dictionary_sense_uid TEXT,
    dictionary_form_uid TEXT,
    dictionary_version TEXT NOT NULL,
    gloss_snapshot TEXT,
    display_form TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    CHECK (dictionary_version <> '')
);

CREATE INDEX idx_lexical_lemma
    ON lexical_units(normalized_lemma, upos);

CREATE TABLE lookup_events (
    id TEXT PRIMARY KEY NOT NULL,              -- one focus session id
    document_id TEXT NOT NULL REFERENCES documents(id) ON DELETE RESTRICT,
    block_id TEXT NOT NULL,
    block_text_hash TEXT NOT NULL,
    occurrence_key TEXT NOT NULL,
    token_start_utf16 INTEGER NOT NULL CHECK (token_start_utf16 >= 0),
    token_end_utf16 INTEGER NOT NULL CHECK (token_end_utf16 > token_start_utf16),
    surface_form TEXT NOT NULL,
    normalized_form TEXT NOT NULL,
    context_sentence TEXT NOT NULL,
    display_payload_hash TEXT NOT NULL,
    display_committed INTEGER NOT NULL DEFAULT 0
        CHECK (display_committed IN (0,1)),
    display_resolution TEXT NOT NULL
        CHECK (display_resolution IN ('RESOLVED','AMBIGUOUS')),
    display_lexical_unit_id TEXT REFERENCES lexical_units(id) ON DELETE RESTRICT,
    candidate_count INTEGER NOT NULL CHECK (candidate_count >= 1),
    resolution TEXT NOT NULL CHECK (resolution IN ('RESOLVED','AMBIGUOUS')),
    resolution_source TEXT CHECK (resolution_source IN ('DIRECT','USER_SELECTED')),
    lexical_unit_id TEXT REFERENCES lexical_units(id) ON DELETE RESTRICT,
    selected_candidate_key TEXT,
    selected_at INTEGER,
    dictionary_version TEXT NOT NULL,
    result_source TEXT NOT NULL
        CHECK (result_source IN ('LOCAL_DICTIONARY','LOCAL_CACHE')),
    trigger TEXT NOT NULL CHECK (trigger IN ('SINGLE_TAP','DOUBLE_TAP')),
    occurred_at INTEGER NOT NULL,
    FOREIGN KEY (document_id, block_id)
        REFERENCES document_blocks(document_id, block_id) ON DELETE RESTRICT,
    FOREIGN KEY (id, selected_candidate_key)
        REFERENCES lookup_candidates(event_id, candidate_key) ON DELETE RESTRICT,
    CHECK (
        (display_resolution = 'RESOLVED'
            AND display_lexical_unit_id IS NOT NULL AND candidate_count = 1)
        OR
        (display_resolution = 'AMBIGUOUS'
            AND display_lexical_unit_id IS NULL AND candidate_count >= 2)
    ),
    CHECK (
        (resolution = 'RESOLVED' AND COALESCE(resolution_source, '') = 'DIRECT'
            AND lexical_unit_id IS NOT NULL AND candidate_count = 1
            AND lexical_unit_id = display_lexical_unit_id
            AND selected_candidate_key IS NULL AND selected_at IS NULL)
        OR
        (resolution = 'RESOLVED' AND COALESCE(resolution_source, '') = 'USER_SELECTED'
            AND lexical_unit_id IS NOT NULL AND candidate_count >= 2
            AND display_resolution = 'AMBIGUOUS'
            AND selected_candidate_key IS NOT NULL AND selected_at IS NOT NULL)
        OR
        (resolution = 'AMBIGUOUS' AND lexical_unit_id IS NULL
            AND candidate_count >= 2 AND resolution_source IS NULL
            AND display_resolution = 'AMBIGUOUS'
            AND selected_candidate_key IS NULL AND selected_at IS NULL)
    )
);

CREATE TRIGGER trg_lookup_selected_candidate
BEFORE UPDATE OF selected_candidate_key, resolution, lexical_unit_id
ON lookup_events
WHEN NEW.selected_candidate_key IS NOT NULL
BEGIN
    SELECT CASE WHEN NOT EXISTS (
        SELECT 1 FROM lookup_candidates c
        WHERE c.event_id = NEW.id
          AND c.candidate_key = NEW.selected_candidate_key
          AND c.dictionary_version = NEW.dictionary_version
          AND c.lexical_unit_id = NEW.lexical_unit_id
          AND EXISTS (
              SELECT 1 FROM lexical_units lu
              WHERE lu.id = NEW.lexical_unit_id
                AND lu.dictionary_version = NEW.dictionary_version
          )
    ) THEN RAISE(ABORT, 'selected candidate/version/unit mismatch') END;
END;

CREATE UNIQUE INDEX idx_lookup_session
    ON lookup_events(id);
CREATE INDEX idx_lookup_document_time
    ON lookup_events(document_id, occurred_at DESC);
CREATE INDEX idx_lookup_lexical_time
    ON lookup_events(lexical_unit_id, occurred_at DESC)
    WHERE lexical_unit_id IS NOT NULL;
CREATE INDEX idx_lookup_occurrence
    ON lookup_events(document_id, occurrence_key);
CREATE INDEX idx_lookup_visible
    ON lookup_events(document_id, occurred_at DESC)
    WHERE display_committed = 1;

CREATE TABLE lookup_candidates (
    event_id TEXT NOT NULL REFERENCES lookup_events(id) ON DELETE CASCADE,
    candidate_key TEXT NOT NULL,
    rank INTEGER NOT NULL CHECK (rank >= 0),
    lexeme_uid TEXT,
    sense_uid TEXT,
    form_uid TEXT,
    lexical_unit_id TEXT REFERENCES lexical_units(id) ON DELETE RESTRICT,
    lemma TEXT NOT NULL,
    pos TEXT,
    upos TEXT,
    gloss TEXT,
    dictionary_version TEXT NOT NULL,
    PRIMARY KEY (event_id, candidate_key),
    UNIQUE (event_id, rank)
);

CREATE INDEX idx_candidates_event_rank
    ON lookup_candidates(event_id, rank);

CREATE TRIGGER trg_lookup_candidate_insert
BEFORE INSERT ON lookup_candidates
BEGIN
    SELECT CASE WHEN NOT EXISTS (
        SELECT 1
        FROM lookup_events e
        WHERE e.id = NEW.event_id
          AND e.display_committed = 0
          AND e.dictionary_version = NEW.dictionary_version
          AND (
              (e.display_resolution = 'RESOLVED'
                  AND NEW.lexical_unit_id = e.display_lexical_unit_id)
              OR e.display_resolution = 'AMBIGUOUS'
          )
          AND (
              NEW.lexical_unit_id IS NULL
              OR EXISTS (
                  SELECT 1 FROM lexical_units lu
                  WHERE lu.id = NEW.lexical_unit_id
                    AND lu.dictionary_version = NEW.dictionary_version
              )
          )
    ) THEN RAISE(ABORT, 'candidate/event/unit version mismatch') END;
END;

CREATE TRIGGER trg_lookup_candidate_immutable
BEFORE UPDATE ON lookup_candidates
BEGIN
    SELECT RAISE(ABORT, 'lookup candidate snapshots are immutable');
END;

CREATE TRIGGER trg_lookup_candidate_delete
BEFORE DELETE ON lookup_candidates
BEGIN
    SELECT RAISE(ABORT, 'lookup candidate snapshots cannot be deleted or replaced');
END;

CREATE TRIGGER trg_lexical_unit_immutable
BEFORE UPDATE ON lexical_units
BEGIN
    SELECT RAISE(ABORT, 'lexical identity snapshots are immutable');
END;

CREATE TRIGGER trg_lexical_unit_delete
BEFORE DELETE ON lexical_units
BEGIN
    SELECT RAISE(ABORT, 'lexical identity rows are referenced by history');
END;

CREATE TRIGGER trg_lookup_event_insert_uncommitted
BEFORE INSERT ON lookup_events
WHEN NEW.display_committed <> 0
BEGIN
    SELECT RAISE(ABORT, 'lookup events must be inserted uncommitted, then finalized');
END;

CREATE TRIGGER trg_lookup_event_finalize_or_promote
BEFORE UPDATE ON lookup_events
WHEN NOT (
    (
        OLD.display_committed = 0
        AND NEW.display_committed = 1
        AND NEW.id IS OLD.id
        AND (SELECT COUNT(*) FROM lookup_candidates c
             WHERE c.event_id = NEW.id) = NEW.candidate_count
        AND (
            (NEW.display_resolution = 'RESOLVED'
                AND NEW.candidate_count = 1
                AND EXISTS (
                    SELECT 1 FROM lookup_candidates c
                    JOIN lexical_units lu ON lu.id = c.lexical_unit_id
                    WHERE c.event_id = NEW.id
                      AND c.lexical_unit_id = NEW.display_lexical_unit_id
                      AND c.dictionary_version = NEW.dictionary_version
                      AND lu.dictionary_version = NEW.dictionary_version
                ))
            OR
            (NEW.display_resolution = 'AMBIGUOUS'
                AND NEW.candidate_count >= 2
                AND NOT EXISTS (
                    SELECT 1 FROM lookup_candidates c
                    WHERE c.event_id = NEW.id
                      AND c.dictionary_version <> NEW.dictionary_version
                ))
        )
        AND NEW.resolution IS OLD.resolution
        AND NEW.resolution_source IS OLD.resolution_source
        AND NEW.lexical_unit_id IS OLD.lexical_unit_id
        AND NEW.selected_candidate_key IS OLD.selected_candidate_key
        AND NEW.selected_at IS OLD.selected_at
        AND NEW.display_payload_hash IS OLD.display_payload_hash
        AND NEW.display_resolution IS OLD.display_resolution
        AND NEW.display_lexical_unit_id IS OLD.display_lexical_unit_id
        AND NEW.candidate_count IS OLD.candidate_count
        AND NEW.document_id IS OLD.document_id
        AND NEW.block_id IS OLD.block_id
        AND NEW.block_text_hash IS OLD.block_text_hash
        AND NEW.occurrence_key IS OLD.occurrence_key
        AND NEW.token_start_utf16 IS OLD.token_start_utf16
        AND NEW.token_end_utf16 IS OLD.token_end_utf16
        AND NEW.surface_form IS OLD.surface_form
        AND NEW.normalized_form IS OLD.normalized_form
        AND NEW.context_sentence IS OLD.context_sentence
        AND NEW.dictionary_version IS OLD.dictionary_version
        AND NEW.result_source IS OLD.result_source
        AND NEW.trigger IS OLD.trigger
        AND NEW.occurred_at IS OLD.occurred_at
    )
    OR
    (
        OLD.display_committed = 1
        AND NEW.display_committed = 1
        AND NEW.id IS OLD.id
        AND OLD.resolution = 'AMBIGUOUS'
        AND NEW.resolution = 'RESOLVED'
        AND NEW.resolution_source = 'USER_SELECTED'
        AND NEW.document_id IS OLD.document_id
        AND NEW.block_id IS OLD.block_id
        AND NEW.block_text_hash IS OLD.block_text_hash
        AND NEW.occurrence_key IS OLD.occurrence_key
        AND NEW.token_start_utf16 IS OLD.token_start_utf16
        AND NEW.token_end_utf16 IS OLD.token_end_utf16
        AND NEW.surface_form IS OLD.surface_form
        AND NEW.normalized_form IS OLD.normalized_form
        AND NEW.context_sentence IS OLD.context_sentence
        AND NEW.display_payload_hash IS OLD.display_payload_hash
        AND NEW.display_resolution IS OLD.display_resolution
        AND NEW.display_lexical_unit_id IS OLD.display_lexical_unit_id
        AND NEW.candidate_count IS OLD.candidate_count
        AND NEW.dictionary_version IS OLD.dictionary_version
        AND NEW.result_source IS OLD.result_source
        AND NEW.trigger IS OLD.trigger
        AND NEW.occurred_at IS OLD.occurred_at
        AND NEW.selected_candidate_key IS NOT NULL
        AND NEW.selected_at IS NOT NULL
        AND NEW.lexical_unit_id IS NOT NULL
    )
)
BEGIN
    SELECT RAISE(ABORT, 'only finalization or one candidate promotion is allowed');
END;

CREATE TABLE saved_words (
    lexical_unit_id TEXT PRIMARY KEY NOT NULL
        REFERENCES lexical_units(id) ON DELETE RESTRICT,
    status TEXT NOT NULL CHECK (status IN ('AUTO_TRACKED','PINNED','KNOWN')),
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL
);
```

`document_blocks.document_end_utf16` is a document-content offset, not a
block-local offset. Block-local token offsets are on lookup events and are bounded
by the block text length by the repository before insert.

## 4. Event qualification

A `LookupEvent` is inserted only after **all** are true:

1. The user explicitly selected a word (Single Tap or the first tap of a Double
   Tap) and that focus session is still active.
2. A local dictionary result was successfully displayed on the active Reader:
   at least one candidate is actually composed/visible, not merely ready in a
   coroutine.
3. The result belongs to the current `documentId`, `blockId`, block-text hash,
   token range and dictionary version.
4. The UI has not already recorded this focus session.

The repository API is an explicit acknowledgement, not a “result arrived” write:

```text
LookupAcknowledgement(
  sessionId, readerLifetimeToken, readerRoute, readerGeneration,
  documentId, blockId, blockTextHash, tokenStartUtf16, tokenEndUtf16,
  surfaceForm, normalizedForm, dictionaryVersion, displayResolution, candidates
)
```

The Reader calls `acknowledgeDisplayedLookup` only when the active Reader has laid
out at least the first candidate row of the matching quick popover/full card and its
effective bounds (after all ancestor clipping) have a positive-area intersection
with the Reader viewport. Attached-window/nonzero-bounds alone,
a clipped-off card, or a callback from an outgoing Reader lifetime is insufficient.
The acknowledgement carries a Reader lifetime/route token, display version and the
complete ordered candidate snapshot (candidate key, rank, lexeme/sense/form UID,
lemma, POS, gloss, dictionary version).

A single serialized `LookupRecorder` receives visibility acknowledgements and
focus-close/change events in arrival order:

- if a close/change is admitted first, the later acknowledgement is rejected;
- if the visibility acknowledgement is admitted first, the complete payload is
  frozen, the UUID is reserved, and the transaction commits even if the card
  closes/rotates immediately afterward;
- admission checks session, Reader lifetime/route, display version, visible
  candidate count, document, block hash, token slice, dictionary version and every
  frozen candidate field before freezing. Visibility is the positive `width*height`
  intersection of the first candidate row's bounds with all ancestor clip bounds and
  the Reader viewport; global bounds alone are not sufficient;
- the write transaction consumes the frozen payload and does not re-check a later
  focus; it only verifies the reserved display hash against the frozen payload;
- once a session/display hash is admitted/reserved, a later re-layout/rotation must
  reuse that reservation and cannot replace it with a new payload;
- no second write is needed after promotion; promotion updates the same event row.

`display_payload_hash` is exactly the `canonicalHash("int0-display-v1", ...)` value
defined in §2.6. It deliberately excludes Reader lifetime, route, generation and
layout/bounds so rotation/re-layout cannot change it for the same session.
`display_resolution`,
`display_lexical_unit_id` and `candidate_count` are immutable display snapshots.
Current `resolution`/`lexical_unit_id` may later change only through candidate
promotion. Retries compare the display hash and all immutable display fields, not
the current promoted resolution.

It is **not** inserted for:

- import, text decoding, document opening or Library scroll;
- Reader scroll, recomposition, rotation, layout or page restoration;
- opening/closing/expanding the card for the same focus session;
- an empty local result (`Missing`);
- a dictionary/database error;
- an LLM request, LLM error or LLM success;
- a background/preprocessing operation (INT0 has none);
- a result that was ready but never became visible before the focus changed.

### 4.1 Session and duplicate suppression

- A new focus selection generates a new `lookupSessionId` (UUID) and a new
  `readerGeneration`.
- The first successfully displayed local result for that session inserts one event
  with `id = lookupSessionId` and freezes `display_payload_hash`, display resolution,
  display lexical unit and candidate snapshots.
- Double Tap, “More”, swipe-up, rotation/recomposition, closing after display and
  retries of the same request reuse the same session and never insert a second
  event. A retry after promotion compares the original display hash and is a no-op;
  it does not compare against the promoted current resolution.
- A new intentional focus after the previous card closes generates a new session
  and may create a new event. This preserves repeated user lookups. A local-cache
  hit in a new session is a valid event (`result_source = LOCAL_CACHE`).
- If the first request fails or is missing, no row is inserted. A retry in the
  same session that is displayed may insert one row.
- The insert is not `INSERT OR IGNORE` over arbitrary constraints. Use this exact
  transaction order:
  1. insert the event with `display_committed=0` (or detect an existing session);
  2. insert all candidate rows with `INSERT OR ABORT`;
  3. verify candidate row count = `candidate_count`, every candidate has the
     event’s dictionary version, every non-null candidate lexical unit has that
     version, direct display has exactly one candidate whose unit equals
     `display_lexical_unit_id`, and ambiguous display has no display unit;
  4. set `display_committed=1`; this is the single finalization update.
  On a primary-key conflict, select the existing committed row and verify
  `display_payload_hash` and every immutable display field. A mismatch is an
  integrity error, not a silent no-op. History queries use
  `display_committed=1` only. A failed/partial transaction rolls back and leaves no
  row. Candidate insert/delete/update triggers prevent late append, deletion,
  replacement or snapshot mutation after finalization; lexical-unit rows are
  immutable and delete-restricted. The frozen payload means a close/rotation after
  admission cannot cancel the durable event.
- The UI must not acknowledge an LLM result as a local lookup; LLM calls never
  invoke this API.

### 4.2 Resolution state machine

- `display_resolution = RESOLVED` + current `resolution_source = DIRECT`: exactly
  one dictionary candidate was displayed (`candidate_count = 1`);
  `display_lexical_unit_id` and current `lexical_unit_id` are that candidate’s
  unit; `selected_candidate_key` is NULL.
- `display_resolution = AMBIGUOUS` and current `resolution = AMBIGUOUS`: more than
  one candidate was displayed (`candidate_count >= 2`); no displayed/current
  lexical unit; `selected_candidate_key` is NULL; all candidates are stored with
  rank/gloss/lexical UID/version.
- `display_resolution = AMBIGUOUS` + current `resolution = RESOLVED` +
  `resolution_source = USER_SELECTED`: the user explicitly selected one of the
  displayed candidates in the same session; `lexical_unit_id` is the candidate’s
  unit; `selected_candidate_key` is one of that event’s candidate keys with the
  same dictionary version; `selected_at` is set. The display snapshot remains
  `AMBIGUOUS`.
- Direct resolution must use a unit/version present in the event’s candidate rows.
  Promotion derives the unit from the selected candidate row; callers cannot pass
  an arbitrary lexical unit ID.
- A direct single lexeme with multiple senses is represented as multiple
  candidates and is therefore `AMBIGUOUS` until selected.
- Candidate promotion is one transaction and one repository path:
  1. select the event `WHERE id=? AND display_resolution='AMBIGUOUS' AND
     resolution='AMBIGUOUS'`;
  2. select the candidate `WHERE event_id=? AND candidate_key=? AND
     dictionary_version=event.dictionary_version`;
  3. derive `lexical_unit_id` from that candidate, not from a caller argument;
  4. update the same event once to `USER_SELECTED`/`RESOLVED` and set `selected_at`;
  5. ensure `saved_words` exists with `AUTO_TRACKED` only if absent; preserve an
     existing `PINNED`/`KNOWN` status.
  A second promotion is a no-op or integrity error, not a new event/row.
- `Missing`, `Error`, stale and LLM states have no event.

### 4.3 SavedWord

- A directly resolved displayed event ensures a `saved_words` row with
  `AUTO_TRACKED` if none exists.
- An ambiguous display creates no SavedWord. Explicit candidate selection may
  create one via the same event’s transaction.
- `+` (future UI) changes it to `PINNED`; `✓` changes it to `KNOWN`. Both preserve
  lookup history.
- SavedWord status is independent of the LLM cache and of any future highlight
  decay calculation.
- Lexical units and SavedWord rows are not deleted by document removal; the
  lexical FK is `RESTRICT`.

## 5. Import, re-import and deletion

- Import is one transaction: document row plus all block rows. Import does not
  create a ReadingProgress row; the document appears in “Want to read” until the
  Reader opens it. The first successful Reader open/progress save creates the row.
- Identical active content is handled by **open existing** only in INT0. The
  unique partial index makes concurrent imports deterministic: one transaction
  inserts, the other catches the unique conflict, selects the active row and
  returns its `documentId`. No second active row is created.
- `content_hash` covers exact decoded text including line endings. LF and CRLF
  inputs are different documents; INT0 does not normalize them to one identity.
- A future soft-deleted match is not active; a new import may create a new active
  document. Physical purge is not implemented.
- A re-import with identical decoded text and the same model/blocks revisions
  preserves the existing document, progress and lookup history by opening it.
- A re-import with different text/model revision creates a distinct document and
  content hash. Old history remains attached to the old document/occurrence.
- INT0 has no delete UI. `documents.deleted_at` is reserved for a future soft
  delete; Library queries only `deleted_at IS NULL`. No physical purge is
  implemented, so history cannot be orphaned by deletion in INT0.
- If a future purge is added, lookup events must retain a document-title snapshot
  and occurrence/context snapshots, or be explicitly deleted with a user-facing
  retention decision. This is a migration/decision item, not silently implemented.

## 6. Migrations and versioning

- `USER_DB_VERSION = 1` for INT0.
- The helper enables WAL with `setWriteAheadLoggingEnabled(true)` before its first
  open, and `onConfigure` enables `setForeignKeyConstraintsEnabled(true)`; these
  are connection/helper configuration, not `onCreate` SQL. `busy_timeout` is set
  on the connection. A helper must not rely on a one-off PRAGMA outside the helper.
- `onCreate` executes `schemas/1.sql`.
- `onUpgrade` uses an explicit ordered migration registry inside the helper’s
  upgrade transaction. Each step is atomic; a failure rolls back to the prior
  version. `onDowngrade` throws immediately; no destructive fallback and no silent
  recreate.
- `PRAGMA user_version` is authoritative. A database with an unknown newer version
  fails closed.
- SQL must run on the API 26 platform SQLite. `ON CONFLICT … DO` and other newer
  syntax are not assumed; prefer plain `INSERT`, `UPDATE`, `SELECT` and
  `INSERT OR ABORT` with explicit conflict verification in Kotlin.
- v1 migrations are additive (`ALTER TABLE ADD COLUMN`, new tables/indexes) and
  run in the helper upgrade transaction without dropping referenced tables.
- A future destructive table rebuild must **not** rely on `PRAGMA foreign_keys=OFF`
  inside the helper transaction: that pragma is a no-op in a transaction and
  dropping a referenced parent fails. It is a separate pre-open migration:
  1. close the helper and take an exclusive file lock;
  2. under the lock, run `wal_checkpoint(TRUNCATE)`; compute SHA-256 of the
     checkpointed main DB file (the expected digest), copy it to a separate backup
     file, compute the copy SHA-256 and compare to the expected digest. Open the
     copy and run `PRAGMA integrity_check`; abort before `BEGIN IMMEDIATE` if the
     digest or integrity check fails;
  3. open a dedicated migration connection, set `foreign_keys=OFF` before
     `BEGIN IMMEDIATE`, rebuild all affected tables with stable IDs, run
     `foreign_key_check` and `integrity_check`, and commit the version bump with
     the rebuild;
  4. close, re-open with foreign keys enabled, and never expose the DB on failure.
  This path is tested on API 26 and requires explicit owner approval before use.
- `onDowngrade` throws immediately so `SQLiteOpenHelper` unwinds its open path; it
  does not perform schema changes or try to keep a writable handle.
- Every schema change requires:
  - a checked-in incremental SQL file and updated `schemas/latest.sql`;
  - a frozen seeded v1 fixture (documents, blocks, progress, events, candidates,
    saved words) committed without personal data;
  - an Android/Robolectric migration test from every prior version to the latest;
  - rollback on injected failure, unchanged IDs/snapshots, unsupported downgrade,
    and `foreign_key_check`/`integrity_check`;
  - a note on whether lexical identity/dictionary version changes require a
    conservative new unit rather than an in-place rewrite.
- Encounter/decay tables, if added later, must reference `lookup_events.id`,
  `occurrence_key`, `lexical_unit_id` and `document_id` without rewriting old rows.
- Dictionary DB version is independent. A dictionary update must not delete user
  history; old lexical units keep their old `dictionary_version`. A new dictionary
  version may create separate SavedWord rows until an explicit concept mapping is
  approved.

## 7. Transactions, concurrency and clocks

- All writes use `beginTransaction()/setTransactionSuccessful()/endTransaction()`.
- `acknowledgeDisplayedLookup` first consumes the already-admitted reservation
  (session/focus/generation checks happen at admission in `LookupRecorder`, not in
  the SQL write). The write transaction then inserts the event with
  `INSERT OR ABORT`, inserts candidates, verifies the exact candidate set, sets
  `display_committed=1` (the explicit finalization update), and ensures SavedWord
  for direct resolution. On primary-key conflict, select and verify the existing
  committed row.
- Candidate promotion is one transaction: validate the selected candidate belongs
  to the event and dictionary version; update the same event once; ensure
  SavedWord only if absent; preserve existing PINNED/KNOWN status.
- Progress updates are upserts keyed by `document_id`, ordered by
  `(reader_lifetime_ordinal, activity_seq)`, not by wall-clock milliseconds. The
  repository allocates every new Reader lifetime as
  `max(persistedOrdinal, processOrdinal) + 1`, so a relaunch after persisted
  lifetime 9 starts at 10+, not 1. The activity sequence is captured before
  debounce. A write is accepted only if its pair is lexicographically newer than
  the stored pair (or no row exists); a delayed debounce/rotation callback from an
  older lifetime cannot overwrite a newer anchor. UI debounces writes; passive
  restoration never writes. Epoch `updated_at` is display metadata only.
  Required test: restore an old position after relaunch, then save a new position
  in the new lifetime; the new position must win.
- Reads use a read-only DAO path; WAL allows concurrent readers/writers.
- No network or Compose state is held inside a transaction.
- `occurred_at`, `created_at`, `updated_at` are epoch milliseconds from a single
  injected clock, so tests can be deterministic.
- The app uses one database instance per process; no cross-process writer is
  supported in INT0.
- A force-stop can lose the interval between the last displayed result/scroll and
  its durable commit. Contract: recovery returns the last committed anchor and
  history rows; it does not claim to preserve uncommitted UI state.

## 8. Validation and required tests

Contract tests (JVM where possible, Android/Robolectric for SQLite):

1. Document content hash stable across BOM/UTF-16 variants after decoding; title
   and source name do not change identity.
2. Two identical imports open the same active document; progress/history survive.
3. Document block IDs and anchors survive process restart.
4. Anchor with matching version restores exactly; changed version marks REBASED
   at block start; missing block returns a transient FALLBACK and never overwrites
   the saved anchor or maps an offset from a different block. An offset inside an
   emoji surrogate pair is rejected on save and restored as transient SAFE_POSITION,
   not silently clamped into valid data.
5. `acknowledgeDisplayedLookup` for a displayed resolved result inserts exactly
   one event and one `AUTO_TRACKED` SavedWord.
6. A result that is ready but not acknowledged, a stale result, a result whose
   focus changed before display, and a result closed before display insert no row.
7. An acknowledged event remains after the card closes; closing is not a second
   event.
8. Double Tap, card expansion, rotation/recomposition and retry with the same
   session insert no second event. A mismatched acknowledgement for an existing
   session is an integrity error, not a silent no-op.
9. New focus after close creates a new session/event (intentional repeat lookup);
   a local-cache hit in a new session is a valid event.
10. Missing/error/import/scroll/LLM calls insert no event.
11. Ambiguous result inserts `AMBIGUOUS` with ≥2 candidates and no lexical unit;
    selecting a candidate from that exact event/dictionary version transitions the
    same event to `RESOLVED`/`USER_SELECTED` and creates one SavedWord. Selecting a
    candidate not in the event, a different dictionary version, or deleting a
    resolved lexical unit is rejected.
12. Promotion preserves an existing `PINNED`/`KNOWN` SavedWord status.
13. Concurrent imports of identical active content produce one document; both
    callers receive the same ID. Re-import after soft delete follows the documented
    active-only rule. The losing writer verifies/returns the committed ID.
    A new Reader lifetime is allocated above the persisted ordinal and can save a
    fresh position after relaunch.
14. Failed foreign key, duplicate session, invalid token range, non-boundary
    offset, wrong block hash or blank form is rejected, leaving previous history
    intact.
15. Progress from an older Reader generation cannot overwrite a newer anchor;
    passive fallback does not overwrite the saved row.
16. Migration from the frozen seeded v1 fixture to the latest preserves all rows
    and passes `PRAGMA foreign_key_check`/`integrity_check`; injected failure rolls
    back; unknown future version fails closed.
17. `context_sentence` is clipped at code-point boundaries and enforced to 4000
    UTF-16 units in the repository test, not only via SQLite `length()`.
18. A direct event with zero candidates or a candidate/unit dictionary-version
    mismatch is rejected by the insert transaction; a second promotion attempt and
    candidate snapshot updates are rejected.
19. Canonical hash vectors cover UTF-8, CRLF/LF, `vino😀` and supplementary
    characters; source/document ranges round-trip through persistence without
    reparsing. The display digest is stable across rotation/re-layout for the same
    admitted session.
20. An event is invisible to history queries until `display_committed=1`; a failed
    finalization rolls back with no partial event. Candidate late append, delete,
    update, replacement and lexical-unit version mutation are rejected.
21. Clipping vectors around a supplementary-character token produce exactly one
    expected string/offsets and never split a surrogate pair; an oversized token is
    rejected.
22. A direct event with zero candidate rows or extra candidate rows, or a v1
    event with a v2 unit, is rejected by the SQL finalization trigger and leaves no
    committed history. A committed insert or session-ID change during finalization
    is rejected.
23. The display payload hash is invariant across Reader rotation/re-layout and
    changes when any persisted candidate field (including unit/UPOS/form UID/gloss/
    rank/version) changes.
24. The pre-open migration backup is copied, SHA-256 verified and integrity-checked
    before `BEGIN IMMEDIATE`; a failed backup aborts without schema changes.

## 9. Deliberate exclusions

- No full encounter/decay algorithm in v1; occurrence keys and lexical IDs are
  stable enough to add it later.
- No LLM result persistence; LLM cache is memory-only and cannot create history.
- No document editing/merge in INT0; future editing must add a content version and
  conservative anchor/history handling before enabling it.
- No automatic migration of old dictionary identities across dictionary versions;
  old events remain readable and are not silently reattributed.

## Alpha User DB v5

**Status** — ACCEPTED WITH LIMITATIONS for the visible-lookup History slice at
`2c87782381779b5d485a2d0b4206643ea1e937a4`. R01–R03 are closed.
[TL decision](https://github.com/fukamatacob/spainish-reader-huider/issues/56#issuecomment-7461964136).

The D4 History slice adds `logical_lookup_roots`, `lookup_display_snapshots`
and `contextual_provisional_units` to the existing User DB. The packaged v4
schema plus `migration-4-5.sql` creates the fresh v5 schema. The same migration
runs after any earlier mandatory upgrades in SQLiteOpenHelper's transaction.
Backfill copies committed legacy event identifiers and admission timestamps to
roots. Historical roots have a null request binding and use their original
dictionary candidate rows for History.

Each new root uses its Reader focus identifier. The root's request binding stores
only the exact context slice, gesture and document/block revision identities.
Snapshots have an immutable per-part slot key and an admission order, preserve
the visible gloss, original role and disposition, and keep source and target
offsets in their separate UTF-16 spaces. An explicit legacy choice remains
separate. Contextual occurrence identity is an opaque UUID keyed by the exact
revision, block, detected source segments, unit kind and language direction.

The root, snapshot and applicable provisional unit or legacy dictionary
projection commit together. Contextual evidence has no foreign key to any
legacy lexical unit. A contextual-only root cannot affect saved words, epochs
or persistent highlighting. Archive and delete retain the historical slices.
Restore verifies the saved source bindings against the supplied text.
The first persisted snapshot determines the heading. Each gloss keeps its own
source segments. A terminal write failure leaves the remaining admitted writes
eligible and preserves the error for the failed command. Dictionary replay
compares the projection presence and payload, including the legacy snapshot,
before accepting an existing entry.

Downgrade remains unsupported. Installation over the owner's data and rollback
require a separate decision and a safe data preservation path. Context-only units
remain in History. Confirmed identity mapping, provisional learning and INT1
remain outside this acceptance.

## Alpha User DB v6

**Status** — ACCEPTED WITH LIMITATIONS for experimental occurrence-scoped
learning and unified Vocabulary at
`eb0c71cf152b0a3c7357db4a28f250b5745f5992`, tree
`e421faee340819ebf44b5e4cfb37fbf404c49199`. R01 and R02 are closed.
[TL decision](https://github.com/fukamatacob/spainish-reader-huider/issues/56#issuecomment-7462904118).

The provisional learning slice adds one status row per existing contextual
occurrence ID. Fresh installations apply the v4 schema followed by the v5 and
v6 additions. Upgrades from v5 backfill `AUTO_TRACKED` from the earliest
committed display that references each provisional unit. Status, snapshot and
unit creation share the existing write transaction. Replay leaves status and
timestamps intact.

Vocabulary combines legacy dictionary and provisional entries in the same
collection. A provisional entry counts distinct History roots. Its latest
display supplies the current gloss, while its immutable displays retain the
exact source and context for inspection. A saved contextual jump checks the
snapshot key, document revision, block hash, context slice and every source
segment. A discontinuous unit anchors on its first segment. Source deletion
makes the jump unavailable while preserving the original evidence and state.
The repository count uses the same distinct saved contexts as the detail view,
including retained contexts whose source is unavailable.

Manual status belongs to one exact unit. A later successful independent focus
can show the occurrence mark again after Known without clearing Known. Marks
cover only the stored source segments. Provisional units have no dictionary
mapping, learning epoch or qualified encounter. Downgrade remains unsupported.


The accepted SHA has four focused Android passes and three matching build/install
hashes. The v5-to-v6 rollback test, Compose flow and offline word/MWE smoke are
evidence from the parent checkpoint. TL reviewed the source and logs without
independent execution or APK inspection. API 26, physical-device behavior,
production quality and licences remain unverified. Full INT1 acceptance and
cross-occurrence semantic identity require separate decisions. Installation
over the owner's data requires separate approval and a safe preservation and
restore procedure. [P1 evidence](https://github.com/fukamatacob/spainish-reader-huider/issues/56#issuecomment-7462856353) · [Parent evidence](https://github.com/fukamatacob/spainish-reader-huider/issues/56#issuecomment-7462553173).
