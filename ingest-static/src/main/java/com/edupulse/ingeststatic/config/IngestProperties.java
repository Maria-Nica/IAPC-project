package com.edupulse.ingeststatic.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Static ingestion settings bound from the "app.ingest" section of application.yaml.
 *
 * @param resourcesDir directory of official documents, mounted read-only in Docker
 * @param chunkSize    target chunk size in tokens
 * @param chunkOverlap tokens repeated from the previous chunk; must be smaller than chunkSize
 * @param onStartup    when true, PDFs are ingested once the application is up
 * @param version      document version written into metadata; the first ingestion is 1
 */
@ConfigurationProperties(prefix = "app.ingest")
public record IngestProperties(
        String resourcesDir,
        int chunkSize,
        int chunkOverlap,
        boolean onStartup,
        int version) {
}
