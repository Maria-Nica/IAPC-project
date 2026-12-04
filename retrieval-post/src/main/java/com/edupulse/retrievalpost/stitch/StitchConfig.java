package com.edupulse.retrievalpost.stitch;

import org.springframework.ai.tokenizer.JTokkitTokenCountEstimator;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(StitchProperties.class)
public class StitchConfig {

    @Bean
    NeighborStitcher neighborStitcher(VectorStore vectorStore, StitchProperties properties) {
        // Same tokenizer family (cl100k) that ingest-static uses to cut the chunks
        return new NeighborStitcher(new QdrantNeighborRepository(vectorStore), new JTokkitTokenCountEstimator(),
                properties.radius(), properties.tokenBudget());
    }
}
