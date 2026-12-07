CREATE TABLE document_rich_metadata (
    document_id TEXT NOT NULL PRIMARY KEY REFERENCES documents(id) ON DELETE CASCADE,
    payload TEXT NOT NULL
);
