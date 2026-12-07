package com.edupulse.retrievalpre.config;

import com.edupulse.retrievalpre.postretrieval.RemotePostRetrievalProcessor;
import com.edupulse.retrievalpre.query.QueryNormalizer;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.generation.augmentation.ContextualQueryAugmenter;
import org.springframework.ai.rag.retrieval.search.DocumentRetriever;
import org.springframework.ai.rag.retrieval.search.VectorStoreDocumentRetriever;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Builds the RetrievalAugmentationAdvisor that searches the OWASP knowledge base stored in Qdrant.
 */
@Component
public class RetrievalAdvisorFactory {

    // Metadata keys written by the ingestion pipeline
    public static final String SOURCE = "source";
    public static final String VERSION = "version";
    public static final String PAGE = "page";
    private static final String UNKNOWN = "unknown";

    private final VectorStore vectorStore;
    private final RagConfigData ragConfigData;
    private final QueryNormalizer queryNormalizer;
    private final RemotePostRetrievalProcessor postRetrieval;

    public RetrievalAdvisorFactory(VectorStore vectorStore, RagConfigData ragConfigData,
                                   QueryNormalizer queryNormalizer, RemotePostRetrievalProcessor postRetrieval) {
        this.vectorStore = vectorStore;
        this.ragConfigData = ragConfigData;
        this.queryNormalizer = queryNormalizer;
        this.postRetrieval = postRetrieval;
    }

    /**
     * @param filterExpression optional metadata filter (e.g. source == 'owasp-top10-2021.pdf'); null means no filter
     */
    public RetrievalAugmentationAdvisor create(Filter.Expression filterExpression) {
        return create(filterExpression, null);
    }

    /**
     * @param filterExpression    optional metadata filter; null means no filter
     * @param similarityThreshold optional threshold for this request (already validated, 0.0 - 1.0);
     *                            null means the configured value
     */
    public RetrievalAugmentationAdvisor create(Filter.Expression filterExpression, Double similarityThreshold) {
        var retrieverBuilder = VectorStoreDocumentRetriever.builder()
                .vectorStore(vectorStore)
                .topK(ragConfigData.topK())
                .similarityThreshold(effectiveThreshold(similarityThreshold));
        if (filterExpression != null) {
            retrieverBuilder.filterExpression(filterExpression);
        }
        DocumentRetriever retriever = retrieverBuilder.build();

        return RetrievalAugmentationAdvisor.builder()
                // Pre-retrieval: clean the question (polite prefixes, trailing "?") before the vector search
                .queryTransformers(queryNormalizer)
                .documentRetriever(retriever)
                // Post-retrieval (Story 4, in retrieval-post): rerank and stitch, then add the citation headers
                .documentPostProcessors(postRetrieval, (query, documents) -> withSourceHeaders(documents))
                // If no relevant chunk is found, the model must refuse instead of answering from its own knowledge
                .queryAugmenter(ContextualQueryAugmenter.builder()
                        .allowEmptyContext(false)
                        .build())
                .build();
    }

    /**
     * The threshold sent with the request wins; otherwise the configured one is used.
     */
    double effectiveThreshold(Double requested) {
        return requested != null ? requested : ragConfigData.similarityThreshold();
    }

    private static List<Document> withSourceHeaders(List<Document> documents) {
        return documents.stream()
                .map(RetrievalAdvisorFactory::withCitationHeader)
                .toList();
    }

    /**
     * The model only sees the chunk text, so the citation header (source, version, page) is prepended to it.
     * Missing metadata is shown as "unknown" instead of failing the request.
     */
    static Document withCitationHeader(Document document) {
        return document.mutate()
                .text("[source:%s, version:%s, page:%s]%n%s".formatted(
                        document.getMetadata().getOrDefault(SOURCE, UNKNOWN),
                        document.getMetadata().getOrDefault(VERSION, UNKNOWN),
                        document.getMetadata().getOrDefault(PAGE, UNKNOWN),
                        document.getText()))
                .build();
    }
}
