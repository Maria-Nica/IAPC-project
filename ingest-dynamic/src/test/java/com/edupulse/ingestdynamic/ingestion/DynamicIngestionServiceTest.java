package com.edupulse.ingestdynamic.ingestion;

import com.edupulse.ingestdynamic.config.DynamicIngestProperties;
import com.edupulse.ingestdynamic.config.DynamicIngestProperties.ConfiguredSource;
import com.edupulse.ingestdynamic.config.DynamicIngestProperties.SourceType;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DynamicIngestionServiceTest {

    @Test
    void continuesWhenOneSourceFails() {
        DynamicIngestProperties properties = new DynamicIngestProperties();
        properties.setAllowedDomains("owasp.org");
        properties.setChunkSize(80);
        properties.setChunkOverlap(20);

        SourceFetcher fetcher = new SourceFetcher(null, properties) {
            @Override
            public FetchedSource fetch(ConfiguredSource source) {
                if (source.url().contains("missing")) {
                    throw new IngestException("Download failed for " + source.url() + " with HTTP 404");
                }
                String body = "Use parameterized queries. ".repeat(30);
                return new FetchedSource(SourceType.WEB_PAGE, source.url(), source.docId(), source.name(),
                        body.getBytes(StandardCharsets.UTF_8), "text/html");
            }
        };

        ContentExtractor extractor = new ContentExtractor() {
            @Override
            public List<Document> extract(FetchedSource source) {
                return List.of(new Document(new String(source.content(), StandardCharsets.UTF_8),
                        java.util.Map.of("page", 1)));
            }
        };

        CapturingStore store = new CapturingStore();
        DynamicIngestionService service = new DynamicIngestionService(
                properties,
                fetcher,
                extractor,
                new DynamicChunkFactory(80, 20),
                store,
                Clock.fixed(Instant.parse("2026-12-06T12:00:00Z"), ZoneOffset.UTC));

        DynamicIngestReport report = service.ingest(List.of(
                new ConfiguredSource(SourceType.WEB_PAGE, "https://owasp.org/good", "good", "Good"),
                new ConfiguredSource(SourceType.WEB_PAGE, "https://owasp.org/missing", "bad", "Bad")));

        assertEquals(1, report.successCount());
        assertEquals(1, report.failureCount());
        assertEquals("INGESTED", report.documents().get(0).status());
        assertEquals("FAILED", report.documents().get(1).status());
        assertTrue(report.documents().get(0).sourceUrl().contains("good"));
        assertTrue(!store.added.isEmpty());
        assertTrue(store.added.getFirst().getFirst().getMetadata().containsKey("source_url"));
        assertTrue(store.added.getFirst().getFirst().getMetadata().containsKey("fetched_at"));
    }

    private static final class CapturingStore implements VectorStore {
        private final List<List<Document>> added = new ArrayList<>();

        @Override
        public void add(List<Document> documents) {
            added.add(List.copyOf(documents));
        }

        @Override
        public void delete(List<String> idList) {
        }

        @Override
        public void delete(Filter.Expression filterExpression) {
        }

        @Override
        public List<Document> similaritySearch(SearchRequest request) {
            return List.of();
        }
    }
}
