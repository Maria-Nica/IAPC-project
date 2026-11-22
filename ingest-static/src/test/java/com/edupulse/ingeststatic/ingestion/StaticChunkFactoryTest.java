package com.edupulse.ingeststatic.ingestion;

import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StaticChunkFactoryTest {

    private static final Instant VALID_FROM = Instant.parse("2026-11-22T18:00:00Z");
    private static final String RELATIVE_PATH = "owasp/top10/owasp-top10-2021.pdf";

    @Test
    void buildsAtLeastTwentyOverlappingChunksWithTheMetadataContract() {
        StaticChunkFactory factory = new StaticChunkFactory(80, 20);
        byte[] content = "pdf-bytes".getBytes();
        List<Document> chunks = factory.build(
                RELATIVE_PATH, content, List.of(page(longText(), 4)), 1, VALID_FROM);

        assertTrue(chunks.size() >= 20, "expected at least 20 chunks, got " + chunks.size());
        String docId = StaticChunkFactory.docIdFor(RELATIVE_PATH);
        for (int i = 0; i < 20; i++) {
            Document chunk = chunks.get(i);
            Map<String, Object> metadata = chunk.getMetadata();
            assertEquals(docId, metadata.get("doc_id"));
            assertEquals(1, metadata.get("version"));
            assertEquals("owasp-top10-2021.pdf", metadata.get("source"));
            assertEquals(4, metadata.get("page"));
            assertEquals(i, metadata.get("chunk_index"));
            assertEquals(StaticChunkFactory.sha256(content), metadata.get("checksum"));
            assertEquals("true", metadata.get("is_latest"));
            assertInstanceOf(String.class, metadata.get("is_latest"));
            assertEquals("2026-11-22T18:00:00Z", metadata.get("valid_from"));
            assertFalse(metadata.containsKey("page_number"));
            assertEquals(StaticChunkFactory.pointId(docId, 1, i).toString(), chunk.getId());
            assertEquals(chunk.getId(), UUID.fromString(chunk.getId()).toString());
        }

        String tail = tail(chunks.get(0).getText(), 24);
        assertTrue(chunks.get(1).getText().contains(tail), "consecutive chunks should overlap");
    }

    @Test
    void reingestionKeepsTheSamePointIds() {
        StaticChunkFactory factory = new StaticChunkFactory(80, 20);
        byte[] content = "pdf-bytes".getBytes();
        List<Document> first = factory.build(RELATIVE_PATH, content, List.of(page(longText(), 1)), 1, VALID_FROM);
        List<Document> second = factory.build(RELATIVE_PATH, content, List.of(page(longText(), 1)), 1, VALID_FROM);

        assertEquals(first.size(), second.size());
        for (int i = 0; i < first.size(); i++) {
            assertEquals(first.get(i).getId(), second.get(i).getId());
        }
        assertEquals(first.size(), first.stream().map(Document::getId).distinct().count());
    }

    @Test
    void renamesPageNumberAndDefaultsWhenTheSourceHasNoPages() {
        StaticChunkFactory factory = new StaticChunkFactory(800, 100);
        Document renamed = factory.build(
                RELATIVE_PATH,
                "abc".getBytes(),
                List.of(page("Broken access control allows users to act outside their permissions.", 7)),
                1,
                VALID_FROM).getFirst();
        assertEquals(7, renamed.getMetadata().get("page"));
        assertFalse(renamed.getMetadata().containsKey("page_number"));

        Document fallback = factory.build(
                "owasp/notes.pdf",
                "abc".getBytes(),
                List.of(new Document("A source without pages still needs a page field.", Map.of())),
                1,
                VALID_FROM).getFirst();
        assertEquals(1, fallback.getMetadata().get("page"));
    }

    @Test
    void samePathKeepsTheSameDocIdWhenTheBytesChange() {
        assertEquals(
                StaticChunkFactory.docIdFor(RELATIVE_PATH),
                StaticChunkFactory.docIdFor(RELATIVE_PATH));
        assertFalse(StaticChunkFactory.docIdFor(RELATIVE_PATH)
                .equals(StaticChunkFactory.docIdFor("owasp/top10/owasp-top10-2025.pdf")));
    }

    @Test
    void rejectsOverlapThatIsNotSmallerThanTheChunk() {
        IngestException error = assertThrows(IngestException.class, () -> new StaticChunkFactory(100, 100));
        assertTrue(error.getMessage().contains("overlap"));
    }

    @Test
    void rejectsAnEmptyPdf() {
        StaticChunkFactory factory = new StaticChunkFactory(80, 10);
        assertThrows(IngestException.class,
                () -> factory.build(RELATIVE_PATH, new byte[0], List.of(page("text", 1)), 1, VALID_FROM));
        assertThrows(IngestException.class,
                () -> factory.build(RELATIVE_PATH, "abc".getBytes(), List.of(), 1, VALID_FROM));
    }

    private static Document page(String text, int pageNumber) {
        return new Document(text, Map.of("page_number", pageNumber));
    }

    private static String longText() {
        StringBuilder body = new StringBuilder();
        for (int i = 0; i < 500; i++) {
            body.append("Guidance ").append(i).append(" says parameterized queries stop SQL injection in Spring Boot. ");
        }
        return body.toString();
    }

    private static String tail(String text, int length) {
        String trimmed = text.strip();
        return trimmed.substring(Math.max(0, trimmed.length() - length));
    }
}
