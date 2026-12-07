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
 * Ingests configured or requested remote sources with versioning.
 * A new edition of the same logical {@code doc_id} keeps the previous chunks and marks them
 * {@code is_latest = "false"}. A single failed source does not stop the batch.
 */
@Service
public class DynamicIngestionService {

    private static final Logger log = LoggerFactory.getLogger(DynamicIngestionService.class);

    private final DynamicIngestProperties properties;
    private final SourceFetcher fetcher;
    private final ContentExtractor extractor;
    private final DynamicChunkFactory chunks;
    private final DocumentVersionStore versions;
    private final VectorStore vectorStore;
    private final Clock clock;

    public DynamicIngestionService(DynamicIngestProperties properties, SourceFetcher fetcher,
                                   ContentExtractor extractor, DynamicChunkFactory chunks,
                                   DocumentVersionStore versions, VectorStore vectorStore, Clock clock) {
        this.properties = properties;
        this.fetcher = fetcher;
        this.extractor = extractor;
        this.chunks = chunks;
        this.versions = versions;
        this.vectorStore = vectorStore;
        this.clock = clock;
    }

    public DynamicIngestReport ingestConfigured() {
        return ingest(properties.getSources(), null);
    }

    public DynamicIngestReport ingestConfigured(Integer explicitVersion) {
        return ingest(properties.getSources(), explicitVersion);
    }

    public DynamicIngestReport ingest(List<ConfiguredSource> sources) {
        return ingest(sources, null);
    }

    public DynamicIngestReport ingest(List<ConfiguredSource> sources, Integer defaultExplicitVersion) {
        if (sources == null || sources.isEmpty()) {
            throw new IngestException("At least one source is required");
        }
        log.info("Dynamic ingestion starting: sources={}", sources.size());
        List<DynamicIngestedDocument> results = new ArrayList<>();
        for (ConfiguredSource source : sources) {
            results.add(ingestOne(source, defaultExplicitVersion));
        }
        DynamicIngestReport report = new DynamicIngestReport(results);
        log.info("Dynamic ingestion finished: success={} failed={}", report.successCount(), report.failureCount());
        return report;
    }

    private DynamicIngestedDocument ingestOne(ConfiguredSource source, Integer defaultExplicitVersion) {
        String url = source == null ? null : source.url();
        try {
            FetchedSource fetched = fetcher.fetch(source);
            String docId = DynamicChunkFactory.resolveDocId(fetched);
            String checksum = DynamicChunkFactory.sha256(fetched.content());

            var latestChecksum = versions.findLatestChecksum(docId);
            if (latestChecksum.isPresent() && latestChecksum.get().equals(checksum)) {
                int current = versions.findLatestVersion(docId).orElse(1);
                log.info("Skipping unchanged remote source docId={} version={} checksum={}", docId, current, checksum);
                return DynamicIngestedDocument.skipped(fetched.name(), fetched.url(), docId, checksum, current, 0);
            }

            int version = resolveVersion(source, docId, defaultExplicitVersion);
            List<Document> pages = extractor.extract(fetched);
            List<Document> documents = chunks.build(fetched, pages, version, clock.instant());

            List<Document> previousLatest = versions.findLatestChunks(docId);
            if (!previousLatest.isEmpty()) {
                versions.markNotLatest(previousLatest);
                log.info("Marked previous version as not latest docId={} previousChunks={}",
                        docId, previousLatest.size());
            }

            vectorStore.add(documents);
            Document first = documents.getFirst();
            log.info("Ingested remote source type={} source={} url={} docId={} version={} chunks={} is_latest=true source_url={} fetched_at={}",
                    fetched.type(), fetched.name(), fetched.url(), docId, version, documents.size(),
                    first.getMetadata().get("source_url"), first.getMetadata().get("fetched_at"));
            return DynamicIngestedDocument.ok(fetched.name(), fetched.url(), docId, checksum, version, documents.size());
        } catch (RuntimeException e) {
            String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            log.warn("Dynamic source failed url={}: {}", url, message);
            return DynamicIngestedDocument.failed(url, message);
        }
    }

    /**
     * Explicit version from the source or the request wins; otherwise the next version after the latest.
     */
    int resolveVersion(ConfiguredSource source, String docId, Integer defaultExplicitVersion) {
        Integer explicit = source != null && source.version() != null ? source.version() : defaultExplicitVersion;
        int latest = versions.findLatestVersion(docId).orElse(0);
        if (explicit != null) {
            if (explicit <= 0) {
                throw new IngestException("version must be a positive integer");
            }
            if (explicit <= latest) {
                throw new IngestException(
                        "Explicit version " + explicit + " must be greater than the current latest version "
                                + latest + " for doc_id " + docId);
            }
            return explicit;
        }
        return latest + 1;
    }
}
