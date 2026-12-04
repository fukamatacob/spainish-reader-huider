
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
