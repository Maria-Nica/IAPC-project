package com.edupulse.retrievalpre.postretrieval;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.Query;
import org.springframework.ai.rag.postretrieval.document.DocumentPostProcessor;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Sends the chunks found by the vector search to retrieval-post (Story 4: reranking and neighbor stitching)
 * and uses the chunks it returns.
 * <p>
 * If retrieval-post is disabled, unreachable, slow or returns an error, the original chunks are kept in
 * their original order, so a question still gets an answer.
 */
public class RemotePostRetrievalProcessor implements DocumentPostProcessor {

    private static final Logger log = LoggerFactory.getLogger(RemotePostRetrievalProcessor.class);

    private final RestClient restClient;
    private final Supplier<URI> serviceUri;
    private final boolean enabled;

    /**
     * @param restClient HTTP client with the configured timeouts
     * @param serviceUri resolves the address of a retrieval-post instance (through Eureka)
     * @param enabled    false keeps the chunks unchanged without calling retrieval-post
     */
    public RemotePostRetrievalProcessor(RestClient restClient, Supplier<URI> serviceUri, boolean enabled) {
        this.restClient = restClient;
        this.serviceUri = serviceUri;
        this.enabled = enabled;
    }

    @Override
    public List<Document> process(Query query, List<Document> documents) {
        if (!enabled || documents.isEmpty()) {
            return documents;
        }
        try {
            URI target = serviceUri.get().resolve("/api/postprocess");
            Response response = restClient.post()
                    .uri(target)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new Request(query.text(), documents.stream().map(RemotePostRetrievalProcessor::toChunk).toList()))
                    .retrieve()
                    .body(Response.class);

            if (response == null || response.documents() == null) {
                log.warn("retrieval-post returned no body; keeping the original {} chunks", documents.size());
                return documents;
            }
            List<Document> processed = response.documents().stream().map(RemotePostRetrievalProcessor::toDocument).toList();
            log.info("retrieval-post: {} chunks in, {} chunks out, steps={}", documents.size(), processed.size(), response.steps());
            return processed;
        } catch (RuntimeException e) {
            log.warn("retrieval-post unavailable ({}); keeping the original order of {} chunks",
                    e.getClass().getSimpleName(), documents.size());
            return documents;
        }
    }

    private static Chunk toChunk(Document document) {
        return new Chunk(document.getId(), document.getText(), document.getMetadata(), document.getScore());
    }

    private static Document toDocument(Chunk chunk) {
        return Document.builder()
                .id(chunk.id())
                .text(chunk.text())
                .metadata(chunk.metadata() == null ? Map.of() : chunk.metadata())
                .score(chunk.score())
                .build();
    }

    // JSON contract with retrieval-post (see retrieval-post's api package)
    record Chunk(String id, String text, Map<String, Object> metadata, Double score) {
    }

    record Request(String query, List<Chunk> documents) {
    }

    record Response(List<Chunk> documents, List<String> steps) {
    }
}
