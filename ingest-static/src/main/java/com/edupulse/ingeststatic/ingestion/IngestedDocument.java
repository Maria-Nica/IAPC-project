package com.edupulse.ingeststatic.ingestion;

/**
 * Outcome of ingesting one PDF. The same docId and point ids are produced every time the file is unchanged.
 */
public record IngestedDocument(
        String source,
        String relativePath,
        String docId,
        String checksum,
        int version,
        int chunks) {
}
