package com.edupulse.ingeststatic.config;

import com.edupulse.ingeststatic.ingestion.AtomicDocumentUpdater;
import com.edupulse.ingeststatic.ingestion.StaticChunkFactory;
import com.edupulse.ingeststatic.manifest.DocumentManifest;
import com.edupulse.ingeststatic.manifest.InMemoryDocumentManifest;
import com.edupulse.ingeststatic.manifest.JdbcDocumentManifest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Clock;

@Configuration
@EnableConfigurationProperties(IngestProperties.class)
public class IngestConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    StaticChunkFactory staticChunkFactory(IngestProperties properties) {
        return new StaticChunkFactory(properties.chunkSize(), properties.chunkOverlap());
    }

    @Bean
    @ConditionalOnBean(JdbcTemplate.class)
    DocumentManifest jdbcDocumentManifest(JdbcTemplate jdbcTemplate) {
        return new JdbcDocumentManifest(jdbcTemplate);
    }

    @Bean
    @ConditionalOnMissingBean(DocumentManifest.class)
    DocumentManifest inMemoryDocumentManifest() {
        return new InMemoryDocumentManifest();
    }

    @Bean
    AtomicDocumentUpdater atomicDocumentUpdater(VectorStore vectorStore, DocumentManifest manifest) {
        return new AtomicDocumentUpdater(vectorStore, manifest);
    }
}
