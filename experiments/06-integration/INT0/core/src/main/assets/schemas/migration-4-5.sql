CREATE TABLE logical_lookup_roots (
    id TEXT NOT NULL PRIMARY KEY,
    document_id TEXT NOT NULL REFERENCES documents(id) ON DELETE RESTRICT,
    block_id TEXT NOT NULL,
    first_admitted_at INTEGER NOT NULL,
    request_binding TEXT
);

CREATE INDEX logical_lookup_history_order
    ON logical_lookup_roots(first_admitted_at DESC, id DESC);

CREATE INDEX logical_lookup_document
    ON logical_lookup_roots(document_id, block_id);

CREATE TABLE contextual_provisional_units (
    id TEXT NOT NULL PRIMARY KEY,
    occurrence_binding TEXT NOT NULL UNIQUE
);

CREATE TABLE lookup_display_snapshots (
    root_id TEXT NOT NULL REFERENCES logical_lookup_roots(id) ON DELETE RESTRICT,
    snapshot_key TEXT NOT NULL,
    admission_order INTEGER NOT NULL CHECK(admission_order >= 0),
    admitted_at INTEGER NOT NULL,
    codec_version INTEGER NOT NULL CHECK(codec_version = 1),
    part TEXT NOT NULL CHECK(part IN ('DICTIONARY', 'CONTEXTUAL')),
    candidate_role TEXT NOT NULL CHECK(candidate_role IN ('PRIMARY', 'ALTERNATIVE')),
    disposition TEXT NOT NULL,
    gloss TEXT NOT NULL CHECK(length(gloss) > 0),
    evidence TEXT NOT NULL,
    provisional_unit_id TEXT REFERENCES contextual_provisional_units(id) ON DELETE RESTRICT,
    PRIMARY KEY (root_id, snapshot_key),
    UNIQUE (root_id, admission_order),
    CHECK ((part = 'CONTEXTUAL') = (provisional_unit_id IS NOT NULL))
);

CREATE TRIGGER logical_lookup_root_immutable BEFORE UPDATE ON logical_lookup_roots
BEGIN SELECT RAISE(ABORT, 'lookup root is immutable'); END;

CREATE TRIGGER lookup_display_snapshot_immutable BEFORE UPDATE ON lookup_display_snapshots
BEGIN SELECT RAISE(ABORT, 'lookup display is immutable'); END;

CREATE TRIGGER contextual_provisional_unit_immutable BEFORE UPDATE ON contextual_provisional_units
BEGIN SELECT RAISE(ABORT, 'provisional occurrence is immutable'); END;

CREATE TRIGGER logical_lookup_root_retained BEFORE DELETE ON logical_lookup_roots
BEGIN SELECT RAISE(ABORT, 'lookup root is retained'); END;

CREATE TRIGGER lookup_display_snapshot_retained BEFORE DELETE ON lookup_display_snapshots
BEGIN SELECT RAISE(ABORT, 'lookup display is retained'); END;

CREATE TRIGGER contextual_provisional_unit_retained BEFORE DELETE ON contextual_provisional_units
BEGIN SELECT RAISE(ABORT, 'provisional occurrence is retained'); END;
