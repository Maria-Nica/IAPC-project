package com.edupulse.ingestdynamic.ingestion;

import com.edupulse.ingestdynamic.config.DynamicIngestProperties;
import com.edupulse.ingestdynamic.config.DynamicIngestProperties.ConfiguredSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;

/**
 * Ingests configured or requested remote sources. A single failed source does not stop the batch.
 */
@Service
public class DynamicIngestionService {

    private static final Logger log = LoggerFactory.getLogger(DynamicIngestionService.class);

    private final DynamicIngestProperties properties;
    private final SourceFetcher fetcher;
    private final ContentExtractor extractor;
    private final DynamicChunkFactory chunks;
    private final VectorStore vectorStore;
    private final Clock clock;

    public DynamicIngestionService(DynamicIngestProperties properties, SourceFetcher fetcher,
                                   ContentExtractor extractor, DynamicChunkFactory chunks,
                                   VectorStore vectorStore, Clock clock) {
        this.properties = properties;
        this.fetcher = fetcher;
        this.extractor = extractor;
        this.chunks = chunks;
        this.vectorStore = vectorStore;
        this.clock = clock;
    }

    public DynamicIngestReport ingestConfigured() {
        return ingest(properties.getSources());
    }

    public DynamicIngestReport ingest(List<ConfiguredSource> sources) {
        if (sources == null || sources.isEmpty()) {
            throw new IngestException("At least one source is required");
        }
        log.info("Dynamic ingestion starting: sources={}", sources.size());
        List<DynamicIngestedDocument> results = new ArrayList<>();
        for (ConfiguredSource source : sources) {
            results.add(ingestOne(source));
        }
        DynamicIngestReport report = new DynamicIngestReport(results);
        log.info("Dynamic ingestion finished: success={} failed={}", report.successCount(), report.failureCount());
        return report;
    }

    private DynamicIngestedDocument ingestOne(ConfiguredSource source) {
        String url = source == null ? null : source.url();
        try {
            FetchedSource fetched = fetcher.fetch(source);
            List<Document> pages = extractor.extract(fetched);
            List<Document> documents = chunks.build(fetched, pages, properties.getVersion(), clock.instant());
            vectorStore.add(documents);
            Document first = documents.getFirst();
            String docId = String.valueOf(first.getMetadata().get("doc_id"));
            String checksum = String.valueOf(first.getMetadata().get("checksum"));
            log.info("Ingested remote source type={} source={} url={} docId={} chunks={} source_url={} fetched_at={}",
                    fetched.type(), fetched.name(), fetched.url(), docId, documents.size(),
                    first.getMetadata().get("source_url"), first.getMetadata().get("fetched_at"));
            return DynamicIngestedDocument.ok(fetched.name(), fetched.url(), docId, checksum,
                    properties.getVersion(), documents.size());
        } catch (RuntimeException e) {
            String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            log.warn("Dynamic source failed url={}: {}", url, message);
            return DynamicIngestedDocument.failed(url, message);
        }
    }
}
