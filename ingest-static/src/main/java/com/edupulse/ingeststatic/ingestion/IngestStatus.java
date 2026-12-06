package com.edupulse.ingeststatic.ingestion;

/**
 * Outcome of one static PDF against the current store.
 */
public enum IngestStatus {
    /** First time this doc_id was written. */
    CREATED,
    /** Checksum changed; old chunks were replaced atomically. */
    UPDATED,
    /** Checksum matched the manifest; Qdrant was left untouched. */
    SKIPPED
}
