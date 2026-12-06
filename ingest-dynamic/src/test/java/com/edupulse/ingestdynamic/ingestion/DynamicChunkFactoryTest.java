package com.edupulse.ingestdynamic.ingestion;

import com.edupulse.ingestdynamic.config.DynamicIngestProperties.SourceType;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DynamicChunkFactoryTest {

    @Test
    void storesSourceUrlAndFetchedAtWithLogicalDocId() {
        DynamicChunkFactory factory = new DynamicChunkFactory(80, 20);
        byte[] body = "Use parameterized queries to prevent SQL injection in Spring Boot applications. ".repeat(40)
                .getBytes(StandardCharsets.UTF_8);
        FetchedSource source = new FetchedSource(
                SourceType.WEB_PAGE,
                "https://cheatsheetseries.owasp.org/cheatsheets/SQL_Injection_Prevention_Cheat_Sheet.html",
                "owasp-cheatsheet-sql-injection",
                "SQL Injection Prevention Cheat Sheet",
                body,
                "text/html");

        List<Document> chunks = factory.build(
                source,
                List.of(new Document(new String(body, StandardCharsets.UTF_8), Map.of("page_number", 1))),
                1,
                Instant.parse("2026-12-06T12:00:00Z"));

        assertTrue(chunks.size() >= 5);
        Document first = chunks.getFirst();
        assertEquals("owasp-cheatsheet-sql-injection", first.getMetadata().get("doc_id"));
        assertEquals("https://cheatsheetseries.owasp.org/cheatsheets/SQL_Injection_Prevention_Cheat_Sheet.html",
                first.getMetadata().get("source_url"));
        assertEquals("2026-12-06T12:00:00Z", first.getMetadata().get("fetched_at"));
        assertEquals("true", first.getMetadata().get("is_latest"));
        assertEquals(1, first.getMetadata().get("page"));
    }
}
