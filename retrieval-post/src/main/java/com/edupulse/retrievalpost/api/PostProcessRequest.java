package com.edupulse.retrievalpost.api;

import java.util.List;

/**
 * @param query     the (normalized) user question
 * @param documents the chunks returned by the vector search, best first
 */
public record PostProcessRequest(String query, List<Chunk> documents) {

    public PostProcessRequest {
        documents = documents == null ? List.of() : List.copyOf(documents);
    }
}
