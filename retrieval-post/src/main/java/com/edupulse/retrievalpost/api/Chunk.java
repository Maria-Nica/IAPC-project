package com.edupulse.retrievalpost.api;

import java.util.Map;

/**
 * One retrieved chunk, as exchanged between retrieval-pre and retrieval-post.
 *
 * @param id       Qdrant point id
 * @param text     chunk text
 * @param metadata chunk metadata (see docs/metadata-schema.md)
 * @param score    similarity score from the vector search (null when unknown)
 */
public record Chunk(String id, String text, Map<String, Object> metadata, Double score) {

    public Chunk {
        metadata = metadata == null ? Map.of() : metadata;
    }
}
