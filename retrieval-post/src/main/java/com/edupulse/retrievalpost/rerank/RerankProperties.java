package com.edupulse.retrievalpost.rerank;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Reranker settings, bound from "app.rerank".
 *
 * @param enabled        false keeps the vector-search order (only the first topK chunks are kept)
 * @param url            base URL of the cross-encoder service (Hugging Face Text Embeddings Inference)
 * @param topN           how many retrieved chunks are reranked
 * @param topK           how many chunks are kept after reranking
 * @param timeoutSeconds how long to wait for the reranker before keeping the original order
 * @param model          the cross-encoder model served by the reranker container (for logs and docs)
 * @param modelRevision  the pinned model revision (Hugging Face commit)
 */
@ConfigurationProperties(prefix = "app.rerank")
public record RerankProperties(boolean enabled, String url, int topN, int topK, int timeoutSeconds,
                               String model, String modelRevision) {

    public RerankProperties {
        topN = topN <= 0 ? 20 : topN;
        topK = topK <= 0 ? 5 : topK;
        timeoutSeconds = timeoutSeconds <= 0 ? 20 : timeoutSeconds;
    }
}
