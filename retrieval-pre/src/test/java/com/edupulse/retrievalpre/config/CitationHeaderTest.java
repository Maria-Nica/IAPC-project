package com.edupulse.retrievalpre.config;

import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Story 4, Task 3: every context block starts with a header with source, version and page.
 */
class CitationHeaderTest {

    @Test
    void headerContainsSourceVersionAndPage() {
        Document chunk = new Document("Use parameterized queries.",
                Map.of("source", "owasp-top10-2021.pdf", "version", 2, "page", 23));

        Document withHeader = RetrievalAdvisorFactory.withCitationHeader(chunk);

        assertThat(withHeader.getText())
                .startsWith("[source:owasp-top10-2021.pdf, version:2, page:23]")
                .endsWith("Use parameterized queries.");
        // The metadata itself is not changed, so citations and filters keep working
        assertThat(withHeader.getMetadata()).containsEntry("version", 2);
    }

    @Test
    void missingMetadataIsShownAsUnknown() {
        Document chunk = new Document("Some text without metadata.", Map.of());

        Document withHeader = RetrievalAdvisorFactory.withCitationHeader(chunk);

        assertThat(withHeader.getText()).startsWith("[source:unknown, version:unknown, page:unknown]");
    }
}
