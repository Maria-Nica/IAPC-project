package com.edupulse.ingestdynamic.ingestion;

import org.springframework.ai.document.Document;

import java.util.List;
import java.util.Optional;

/**
 * Reads and updates version metadata for a logical {@code doc_id} in Qdrant.
 */
public interface DocumentVersionStore {

    /**
     * Highest version number currently stored for the document, if any.
     */
    Optional<Integer> findLatestVersion(String docId);

    /**
     * Checksum of the current {@code is_latest = "true"} chunks, if any.
     */
    Optional<String> findLatestChecksum(String docId);

    /**
     * Chunks currently marked {@code is_latest = "true"} for the document.
     */
    List<Document> findLatestChunks(String docId);

    /**
     * Marks the given chunks as {@code is_latest = "false"} (upserts the same point ids).
     */
    void markNotLatest(List<Document> chunks);
}
