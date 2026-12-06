package com.edupulse.ingestdynamic.ingestion;

import com.edupulse.ingestdynamic.config.DynamicIngestProperties.SourceType;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContentExtractorTest {

    private final ContentExtractor extractor = new ContentExtractor();

    @Test
    void removesWebBoilerplateAndKeepsArticleText() {
        String html = """
                <html><body>
                <nav>Home About Login</nav>
                <article><h1>SQL Injection</h1><p>Use parameterized queries.</p></article>
                <footer>Copyright OWASP</footer>
                </body></html>
                """;
        FetchedSource source = new FetchedSource(SourceType.WEB_PAGE,
                "https://cheatsheetseries.owasp.org/x.html",
                "sql",
                "SQL",
                html.getBytes(StandardCharsets.UTF_8),
                "text/html");

        List<Document> docs = extractor.extract(source);
        String text = docs.getFirst().getText();
        assertTrue(text.contains("parameterized queries"));
        assertFalse(text.contains("Login"));
        assertFalse(text.contains("Copyright"));
    }

    @Test
    void stripsMarkdownFromRepoDocs() {
        String markdown = """
                # Query Parameterization
                Use `PreparedStatement` instead of string concatenation.
                [OWASP](https://owasp.org)
                """;
        FetchedSource source = new FetchedSource(SourceType.REPO_DOCS,
                "https://raw.githubusercontent.com/OWASP/CheatSheetSeries/master/cheatsheets/x.md",
                "query",
                "Query",
                markdown.getBytes(StandardCharsets.UTF_8),
                "text/plain");

        String text = extractor.extract(source).getFirst().getText();
        assertTrue(text.contains("PreparedStatement"));
        assertTrue(text.contains("OWASP"));
        assertFalse(text.contains("]("));
    }
}
