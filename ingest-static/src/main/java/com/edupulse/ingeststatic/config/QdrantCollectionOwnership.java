package com.edupulse.ingeststatic.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * ingest-static is the only service allowed to create the Qdrant collection.
 * retrieval-pre and retrieval-post keep initialize-schema set to false and expect the collection to exist.
 */
@Component
public class QdrantCollectionOwnership {

    private static final Logger log = LoggerFactory.getLogger(QdrantCollectionOwnership.class);

    public QdrantCollectionOwnership(
            @Value("${spring.ai.vectorstore.qdrant.initialize-schema:false}") boolean initializeSchema,
            @Value("${spring.ai.vectorstore.qdrant.collection-name:edupulse_rag}") String collectionName) {
        if (!initializeSchema) {
            throw new IllegalStateException(
                    "ingest-static is the only service that creates the Qdrant collection; "
                            + "spring.ai.vectorstore.qdrant.initialize-schema must be true");
        }
        log.info("Qdrant collection '{}' is created by ingest-static when it is missing (initialize-schema: true)",
                collectionName);
    }
}
