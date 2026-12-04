package com.edupulse.retrievalpost.rerank;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import java.util.List;

/**
 * Calls the /rerank endpoint of Hugging Face Text Embeddings Inference (TEI), which serves the cross-encoder.
 * Texts longer than the model's input limit (512 tokens for bge-reranker-base) are truncated by TEI.
 */
public class TeiRerankerClient implements RerankerClient {

    private final RestClient restClient;

    public TeiRerankerClient(RestClient restClient) {
        this.restClient = restClient;
    }

    @Override
    public List<Score> rerank(String query, List<String> texts) {
        List<Score> scores = restClient.post()
                .uri("/rerank")
                .contentType(MediaType.APPLICATION_JSON)
                .body(new Request(query, texts, true))
                .retrieve()
                .body(new ParameterizedTypeReference<List<Score>>() {
                });
        return scores == null ? List.of() : scores;
    }

    record Request(String query, List<String> texts, boolean truncate) {
    }
}
