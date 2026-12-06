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
    deleted_at INTEGER,
    archived_at INTEGER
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

CREATE TABLE learning_epochs (
    lexical_unit_id TEXT PRIMARY KEY NOT NULL
        REFERENCES saved_words(lexical_unit_id) ON DELETE RESTRICT,
    epoch INTEGER NOT NULL DEFAULT 0 CHECK (epoch >= 0),
    reset_event_id TEXT REFERENCES lookup_events(id) ON DELETE RESTRICT,
    reset_block_id TEXT,
    reset_sentence_start_utf16 INTEGER
        CHECK (reset_sentence_start_utf16 IS NULL OR reset_sentence_start_utf16 >= 0),
    reset_sentence_end_utf16 INTEGER
        CHECK (reset_sentence_end_utf16 IS NULL
               OR reset_sentence_end_utf16 > reset_sentence_start_utf16),
    CHECK (
        (reset_block_id IS NULL
            AND reset_sentence_start_utf16 IS NULL
            AND reset_sentence_end_utf16 IS NULL)
        OR
        (reset_block_id IS NOT NULL
            AND reset_sentence_start_utf16 IS NOT NULL
            AND reset_sentence_end_utf16 IS NOT NULL)
    )
);

CREATE TABLE learning_encounters (
    lexical_unit_id TEXT NOT NULL
        REFERENCES saved_words(lexical_unit_id) ON DELETE RESTRICT,
    sentence_key TEXT NOT NULL,
    epoch INTEGER NOT NULL CHECK (epoch >= 0),
    content_hash TEXT NOT NULL,
    document_model_version TEXT NOT NULL,
    blocks_revision INTEGER NOT NULL CHECK (blocks_revision >= 0),
    document_id TEXT NOT NULL,
    block_id TEXT NOT NULL,
    block_ordinal INTEGER NOT NULL CHECK (block_ordinal >= 0),
    block_text_hash TEXT NOT NULL,
    sentence_start_utf16 INTEGER NOT NULL CHECK (sentence_start_utf16 >= 0),
    sentence_end_utf16 INTEGER NOT NULL
        CHECK (sentence_end_utf16 > sentence_start_utf16),
    evidence_lookup_event_id TEXT NOT NULL
        REFERENCES lookup_events(id) ON DELETE RESTRICT,
    recorded_at INTEGER NOT NULL,
    PRIMARY KEY (lexical_unit_id, sentence_key),
    FOREIGN KEY (document_id, block_id)
        REFERENCES document_blocks(document_id, block_id) ON DELETE RESTRICT
);

CREATE INDEX idx_encounters_unit_epoch
    ON learning_encounters(lexical_unit_id, epoch);

CREATE TABLE deleted_context_positions (
    event_id TEXT PRIMARY KEY NOT NULL REFERENCES lookup_events(id) ON DELETE RESTRICT,
    sentence_start_utf16 INTEGER NOT NULL CHECK (sentence_start_utf16 >= 0),
    sentence_end_utf16 INTEGER NOT NULL CHECK (sentence_end_utf16 > sentence_start_utf16)
);
