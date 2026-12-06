CREATE TABLE provisional_learning_status (
    provisional_unit_id TEXT NOT NULL PRIMARY KEY
        REFERENCES contextual_provisional_units(id) ON DELETE RESTRICT,
    status TEXT NOT NULL CHECK(status IN ('AUTO_TRACKED', 'PINNED', 'KNOWN')),
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL
);

CREATE INDEX lookup_display_provisional_recency
    ON lookup_display_snapshots(provisional_unit_id, admitted_at DESC, root_id DESC, admission_order DESC);
