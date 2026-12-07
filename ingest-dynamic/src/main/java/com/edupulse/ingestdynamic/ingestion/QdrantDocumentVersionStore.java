package com.edupulse.ingestdynamic.ingestion;

import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Uses filtered Qdrant searches (score ignored) to inspect and demote document versions.
 */
@Component
public class QdrantDocumentVersionStore implements DocumentVersionStore {

    private static final int SCAN_TOP_K = 10_000;

    private final VectorStore vectorStore;

    public QdrantDocumentVersionStore(VectorStore vectorStore) {
        this.vectorStore = vectorStore;
    }

    @Override
    public Optional<Integer> findLatestVersion(String docId) {
        return findByDocId(docId).stream()
                .map(document -> ((Number) document.getMetadata().get("version")).intValue())
                .max(Integer::compareTo);
    }

    @Override
    public Optional<String> findLatestChecksum(String docId) {
        return findLatestChunks(docId).stream()
                .map(document -> String.valueOf(document.getMetadata().get("checksum")))
                .findFirst();
    }

    @Override
    public List<Document> findLatestChunks(String docId) {
        FilterExpressionBuilder b = new FilterExpressionBuilder();
        Filter.Expression filter = b.and(b.eq("doc_id", docId), b.eq("is_latest", "true")).build();
        return search(filter);
    }

    @Override
    public void markNotLatest(List<Document> chunks) {
        if (chunks == null || chunks.isEmpty()) {
            return;
        }
        List<Document> demoted = new ArrayList<>(chunks.size());
        for (Document chunk : chunks) {
            Map<String, Object> metadata = new LinkedHashMap<>(chunk.getMetadata());
            metadata.put("is_latest", "false");
            demoted.add(new Document(chunk.getId(), chunk.getText(), metadata));
        }
        vectorStore.add(demoted);
    }

    private List<Document> findByDocId(String docId) {
        FilterExpressionBuilder b = new FilterExpressionBuilder();
        return search(b.eq("doc_id", docId).build());
    }

    private List<Document> search(Filter.Expression filter) {
        SearchRequest request = SearchRequest.builder()
                .query("version")
                .topK(SCAN_TOP_K)
                .similarityThresholdAll()
                .filterExpression(filter)
                .build();
        return vectorStore.similaritySearch(request);
    }
}
