package com.edupulse.ingeststatic.ingestion;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Optional boot-time ingestion. Left off unless APP_INGEST_ON_STARTUP=true, so a normal start
 * only creates the Qdrant collection and does not call the embedding API.
 */
@Component
@ConditionalOnProperty(name = "app.ingest.on-startup", havingValue = "true")
public class IngestOnStartup implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(IngestOnStartup.class);

    private final PdfIngestionService ingestionService;

    public IngestOnStartup(PdfIngestionService ingestionService) {
        this.ingestionService = ingestionService;
    }

    @Override
    public void run(ApplicationArguments args) {
        log.info("Running static PDF ingestion on startup");
        IngestReport report = ingestionService.ingestAll();
        log.info("Startup ingestion stored documents={} chunks={}", report.documents().size(), report.chunkCount());
    }
}
