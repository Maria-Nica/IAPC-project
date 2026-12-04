package com.edupulse.retrievalpost.api;

import java.util.List;

/**
 * @param documents the chunks to give to the model, in the order to use
 * @param steps     the post-retrieval steps that were applied, for logs and debugging
 */
public record PostProcessResponse(List<Chunk> documents, List<String> steps) {
}
