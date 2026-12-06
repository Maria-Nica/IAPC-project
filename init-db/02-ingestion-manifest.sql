-- Story 1 Task 2: checksum manifest for static documents.
-- Used to skip unchanged files and to know which Qdrant point ids to replace.

CREATE TABLE IF NOT EXISTS ingestion.static_document (
    doc_id       TEXT PRIMARY KEY,
    relative_path TEXT NOT NULL,
    source       TEXT NOT NULL,
    checksum     TEXT NOT NULL,
    chunk_count  INTEGER NOT NULL CHECK (chunk_count >= 0),
    version      INTEGER NOT NULL DEFAULT 1,
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
