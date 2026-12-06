package com.edupulse.ingestdynamic.ingestion;

import com.edupulse.ingestdynamic.config.DynamicIngestProperties.SourceType;

/**
 * Bytes and identity for one remote source after download and validation.
 */
public record FetchedSource(
        SourceType type,
        String url,
        String docId,
        String name,
        byte[] content,
        String contentType) {
}
