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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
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

        ContentExtractor extractor = pagesAsWholeDocument();
        InMemoryStore store = new InMemoryStore();
        DynamicIngestionService service = service(properties, fetcher, extractor, store);

        DynamicIngestReport report = service.ingest(List.of(
                new ConfiguredSource(SourceType.WEB_PAGE, "https://owasp.org/good", "good", "Good", null),
                new ConfiguredSource(SourceType.WEB_PAGE, "https://owasp.org/missing", "bad", "Bad", null)));

        assertEquals(1, report.successCount());
        assertEquals(1, report.failureCount());
        assertEquals("INGESTED", report.documents().get(0).status());
        assertEquals("FAILED", report.documents().get(1).status());
        assertTrue(report.documents().get(0).sourceUrl().contains("good"));
        assertTrue(!store.points.isEmpty());
        Document first = store.points.values().iterator().next();
        assertTrue(first.getMetadata().containsKey("source_url"));
        assertTrue(first.getMetadata().containsKey("fetched_at"));
    }

    @Test
    void keepsTwoVersionsAndMarksTheOldOneNotLatest() {
        DynamicIngestProperties properties = baseProperties();
        MutableBodyFetcher fetcher = new MutableBodyFetcher(properties, "edition-one body ".repeat(40));
        InMemoryStore store = new InMemoryStore();
        DynamicIngestionService service = service(properties, fetcher, pagesAsWholeDocument(), store);

        ConfiguredSource source = new ConfiguredSource(
                SourceType.WEB_PAGE, "https://owasp.org/Top10", "owasp-top10", "OWASP Top 10", null);

        DynamicIngestReport first = service.ingest(List.of(source));
        assertEquals(1, first.successCount());
        assertEquals(1, first.documents().getFirst().version());
        assertEquals("INGESTED", first.documents().getFirst().status());

        fetcher.body = "edition-two body with injection prevention. ".repeat(40);
        DynamicIngestReport second = service.ingest(List.of(source));
        assertEquals(1, second.successCount());
        assertEquals(2, second.documents().getFirst().version());
        assertEquals("INGESTED", second.documents().getFirst().status());

        List<Document> v1 = store.chunksFor("owasp-top10", 1);
        List<Document> v2 = store.chunksFor("owasp-top10", 2);
        assertTrue(!v1.isEmpty());
        assertTrue(!v2.isEmpty());
        assertTrue(v1.stream().allMatch(document -> "false".equals(document.getMetadata().get("is_latest"))));
        assertTrue(v2.stream().allMatch(document -> "true".equals(document.getMetadata().get("is_latest"))));
        assertEquals(Optional.of(2), store.findLatestVersion("owasp-top10"));
    }

    @Test
    void skipsUnchangedContentAndHonorsExplicitVersion() {
        DynamicIngestProperties properties = baseProperties();
        MutableBodyFetcher fetcher = new MutableBodyFetcher(properties, "stable content ".repeat(40));
        InMemoryStore store = new InMemoryStore();
        DynamicIngestionService service = service(properties, fetcher, pagesAsWholeDocument(), store);

        ConfiguredSource source = new ConfiguredSource(
                SourceType.WEB_PAGE, "https://owasp.org/ASVS", "owasp-asvs", "ASVS", null);

        assertEquals(1, service.ingest(List.of(source)).documents().getFirst().version());

        DynamicIngestedDocument skipped = service.ingest(List.of(source)).documents().getFirst();
        assertEquals("SKIPPED", skipped.status());
        assertEquals(1, skipped.version());
        assertEquals(Optional.of(1), store.findLatestVersion("owasp-asvs"));

        fetcher.body = "revised asvs guidance ".repeat(40);
        DynamicIngestedDocument explicit = service.ingest(List.of(source), 5).documents().getFirst();
        assertEquals("INGESTED", explicit.status());
        assertEquals(5, explicit.version());
        assertTrue(store.chunksFor("owasp-asvs", 1).stream()
                .allMatch(document -> "false".equals(document.getMetadata().get("is_latest"))));
        assertTrue(store.chunksFor("owasp-asvs", 5).stream()
                .allMatch(document -> "true".equals(document.getMetadata().get("is_latest"))));

        assertThrows(IngestException.class,
                () -> service.resolveVersion(source, "owasp-asvs", 5));
    }

    private static DynamicIngestProperties baseProperties() {
        DynamicIngestProperties properties = new DynamicIngestProperties();
        properties.setAllowedDomains("owasp.org");
        properties.setChunkSize(80);
        properties.setChunkOverlap(20);
        return properties;
    }

    private static DynamicIngestionService service(DynamicIngestProperties properties, SourceFetcher fetcher,
                                                   ContentExtractor extractor, InMemoryStore store) {
        return new DynamicIngestionService(
                properties,
                fetcher,
                extractor,
                new DynamicChunkFactory(80, 20),
                store,
                store,
                Clock.fixed(Instant.parse("2026-12-06T12:00:00Z"), ZoneOffset.UTC));
    }

    private static ContentExtractor pagesAsWholeDocument() {
        return new ContentExtractor() {
            @Override
            public List<Document> extract(FetchedSource source) {
                return List.of(new Document(new String(source.content(), StandardCharsets.UTF_8),
                        Map.of("page", 1)));
            }
        };
    }

    private static final class MutableBodyFetcher extends SourceFetcher {
        private String body;

        private MutableBodyFetcher(DynamicIngestProperties properties, String body) {
            super(null, properties);
            this.body = body;
        }

        @Override
        public FetchedSource fetch(ConfiguredSource source) {
            return new FetchedSource(SourceType.WEB_PAGE, source.url(), source.docId(), source.name(),
                    body.getBytes(StandardCharsets.UTF_8), "text/html");
        }
    }

    private static final class InMemoryStore implements VectorStore, DocumentVersionStore {
        private final Map<String, Document> points = new LinkedHashMap<>();

        @Override
        public void add(List<Document> documents) {
            for (Document document : documents) {
                points.put(document.getId(), document);
            }
        }

        @Override
        public void delete(List<String> idList) {
            idList.forEach(points::remove);
        }

        @Override
        public void delete(Filter.Expression filterExpression) {
        }

        @Override
        public List<Document> similaritySearch(SearchRequest request) {
            return List.copyOf(points.values());
        }

        @Override
        public Optional<Integer> findLatestVersion(String docId) {
            return points.values().stream()
                    .filter(document -> docId.equals(document.getMetadata().get("doc_id")))
                    .map(document -> ((Number) document.getMetadata().get("version")).intValue())
                    .max(Integer::compareTo);
        }

        @Override
        public Optional<String> findLatestChecksum(String docId) {
            return findLatestChunks(docId).stream()
                    .map(document -> String.valueOf(document.getMetadata().get("checksum")))
                    .findFirst();
        }

        @Override
        public List<Document> findLatestChunks(String docId) {
            return points.values().stream()
                    .filter(document -> docId.equals(document.getMetadata().get("doc_id")))
                    .filter(document -> "true".equals(document.getMetadata().get("is_latest")))
                    .toList();
        }

        @Override
        public void markNotLatest(List<Document> chunks) {
            List<Document> demoted = new ArrayList<>(chunks.size());
            for (Document chunk : chunks) {
                Map<String, Object> metadata = new LinkedHashMap<>(chunk.getMetadata());
                metadata.put("is_latest", "false");
                demoted.add(new Document(chunk.getId(), chunk.getText(), metadata));
            }
            add(demoted);
        }

        List<Document> chunksFor(String docId, int version) {
            return points.values().stream()
                    .filter(document -> docId.equals(document.getMetadata().get("doc_id")))
                    .filter(document -> version == ((Number) document.getMetadata().get("version")).intValue())
                    .toList();
        }
    }
}
