package com.edupulse.ingeststatic.ingestion;

import com.edupulse.ingeststatic.manifest.DocumentManifestEntry;
import com.edupulse.ingeststatic.manifest.InMemoryDocumentManifest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AtomicDocumentUpdaterTest {

    private InMemoryDocumentManifest manifest;
    private MapBackedVectorStore store;
    private AtomicDocumentUpdater updater;
    private StaticChunkFactory factory;

    @BeforeEach
    void setUp() {
        manifest = new InMemoryDocumentManifest();
        store = new MapBackedVectorStore();
        updater = new AtomicDocumentUpdater(store, manifest);
        factory = new StaticChunkFactory(80, 20);
    }

    @Test
    void skipsUnchangedChecksumAndLeavesStoreUntouched() {
        List<Document> first = chunks("same-bytes", longText(40));
        IngestedDocument created = updater.write("owasp/a.pdf", first);
        int pointsAfterCreate = store.points.size();

        IngestedDocument skipped = updater.write("owasp/a.pdf", chunks("same-bytes", longText(40)));

        assertEquals(IngestStatus.CREATED, created.status());
        assertEquals(IngestStatus.SKIPPED, skipped.status());
        assertEquals(created.chunks(), skipped.chunks());
        assertEquals(pointsAfterCreate, store.points.size());
        assertEquals(1, store.addCalls.get());
    }

    @Test
    void replacesChangedFileAndDropsOrphanChunkIds() {
        List<Document> first = chunks("v1", longText(60));
        IngestedDocument created = updater.write("owasp/a.pdf", first);
        assertTrue(created.chunks() >= 5, "need several chunks so a shorter update leaves orphans");

        List<Document> second = chunks("v2", "Short replacement text that fits in fewer chunks.");
        IngestedDocument updated = updater.write("owasp/a.pdf", second);

        assertEquals(IngestStatus.UPDATED, updated.status());
        assertTrue(updated.chunks() < created.chunks());
        assertEquals(updated.chunks(), store.points.size());
        assertEquals(updated.checksum(), manifest.find(created.docId()).orElseThrow().checksum());
        assertEquals(updated.chunks(), manifest.find(created.docId()).orElseThrow().chunkCount());

        String orphanId = StaticChunkFactory.pointId(created.docId(), 1, created.chunks() - 1).toString();
        assertTrue(!store.points.containsKey(orphanId));
    }

    @Test
    void stagingFailureLeavesPreviousVersionIntact() {
        List<Document> first = chunks("v1", longText(30));
        IngestedDocument created = updater.write("owasp/a.pdf", first);
        Map<String, Document> snapshot = Map.copyOf(store.points);

        store.failNextAdd = true;
        IngestException error = assertThrows(IngestException.class,
                () -> updater.write("owasp/a.pdf", chunks("v2", longText(30) + " changed")));

        assertTrue(error.getMessage().contains("previous version left intact"));
        assertEquals(snapshot.keySet(), store.points.keySet());
        assertEquals(created.checksum(), manifest.find(created.docId()).orElseThrow().checksum());
    }

    @Test
    void recordsChunkCountInTheManifest() {
        List<Document> docs = chunks("abc", longText(25));
        IngestedDocument created = updater.write("owasp/count.pdf", docs);
        DocumentManifestEntry entry = manifest.find(created.docId()).orElseThrow();
        assertEquals(created.chunks(), entry.chunkCount());
        assertEquals(docs.size(), entry.chunkCount());
    }

    private List<Document> chunks(String fileBytes, String text) {
        return factory.build(
                "owasp/a.pdf",
                fileBytes.getBytes(),
                List.of(new Document(text, Map.of("page_number", 1))),
                1,
                Instant.parse("2026-12-06T10:00:00Z"));
    }

    private static String longText(int sentences) {
        StringBuilder body = new StringBuilder();
        for (int i = 0; i < sentences; i++) {
            body.append("Guidance ").append(i).append(" says parameterized queries stop SQL injection. ");
        }
        return body.toString();
    }

    private static final class MapBackedVectorStore implements VectorStore {
        private final Map<String, Document> points = new LinkedHashMap<>();
        private final AtomicInteger addCalls = new AtomicInteger();
        private boolean failNextAdd;

        @Override
        public void add(List<Document> documents) {
            if (failNextAdd) {
                failNextAdd = false;
                throw new RuntimeException("simulated staging failure");
            }
            addCalls.incrementAndGet();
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
            return new ArrayList<>(points.values());
        }
    }
}
