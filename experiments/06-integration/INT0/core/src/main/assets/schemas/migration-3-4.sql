CREATE TABLE deleted_context_positions (
    event_id TEXT PRIMARY KEY NOT NULL REFERENCES lookup_events(id) ON DELETE RESTRICT,
    sentence_start_utf16 INTEGER NOT NULL CHECK (sentence_start_utf16 >= 0),
    sentence_end_utf16 INTEGER NOT NULL CHECK (sentence_end_utf16 > sentence_start_utf16)
);
