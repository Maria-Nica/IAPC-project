package com.edupulse.ingeststatic.manifest;

/**
 * Last successful static ingestion recorded for a doc_id.
 */
public record DocumentManifestEntry(
        String docId,
        String relativePath,
        String source,
        String checksum,
        int chunkCount,
        int version) {
}
