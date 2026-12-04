package com.edupulse.retrievalpost.stitch;

import com.edupulse.retrievalpost.api.Chunk;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;

import java.util.List;

/**
 * Looks up neighbor chunks in Qdrant with a metadata filter on doc_id, version and a chunk_index range,
 * as in the course's NeighborStitchPostProcessor. The filter guarantees that no other document or version
 * is returned; the similarity score is not used.
 */
public class QdrantNeighborRepository implements NeighborRepository {

    private final VectorStore vectorStore;

    public QdrantNeighborRepository(VectorStore vectorStore) {
        this.vectorStore = vectorStore;
    }

    @Override
    public List<Chunk> findRange(String docId, Number version, int fromIndex, int toIndex, String query) {
        FilterExpressionBuilder b = new FilterExpressionBuilder();
        Filter.Expression filter = b.and(
                b.and(b.eq("doc_id", docId), b.eq("version", version)),
                b.and(b.gte("chunk_index", fromIndex), b.lte("chunk_index", toIndex))).build();

        SearchRequest request = SearchRequest.builder()
                .query(query)
                .topK(toIndex - fromIndex + 1)
                .similarityThresholdAll()
                .filterExpression(filter)
                .build();

        return vectorStore.similaritySearch(request).stream()
                .map(d -> new Chunk(d.getId(), d.getText(), d.getMetadata(), d.getScore()))
                .toList();
    }
}
