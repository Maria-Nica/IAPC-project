package com.edupulse.ingestdynamic.ingestion;

import com.edupulse.ingestdynamic.config.DynamicIngestProperties.SourceType;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.pdf.PagePdfDocumentReader;
import org.springframework.ai.reader.pdf.config.PdfDocumentReaderConfig;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * Turns downloaded bytes into page-like documents, stripping HTML boilerplate for web and repo pages.
 */
@Component
public class ContentExtractor {

    public List<Document> extract(FetchedSource source) {
        return switch (source.type()) {
            case REMOTE_PDF -> readPdf(source);
            case WEB_PAGE, REPO_DOCS -> readTextOrHtml(source);
        };
    }

    private List<Document> readPdf(FetchedSource source) {
        try {
            PagePdfDocumentReader reader = new PagePdfDocumentReader(
                    new ByteArrayResource(source.content()) {
                        @Override
                        public String getFilename() {
                            return "remote.pdf";
                        }
                    },
                    PdfDocumentReaderConfig.builder().withPagesPerDocument(1).build());
            List<Document> pages = reader.read();
            if (pages.isEmpty()) {
                throw new IngestException("Remote PDF produced no text: " + source.url());
            }
            return pages;
        } catch (IngestException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new IngestException("Could not parse remote PDF: " + source.url());
        }
    }

    private List<Document> readTextOrHtml(FetchedSource source) {
        String raw = new String(source.content(), StandardCharsets.UTF_8);
        String contentType = source.contentType() == null ? "" : source.contentType().toLowerCase();
        boolean looksHtml = contentType.contains("html")
                || raw.toLowerCase().contains("<html")
                || raw.toLowerCase().contains("<body");
        boolean markdown = source.type() == SourceType.REPO_DOCS
                && (source.url().endsWith(".md") || contentType.contains("markdown") || contentType.contains("text/plain"));

        String text;
        if (looksHtml) {
            text = stripBoilerplate(raw, source.url());
        } else if (markdown) {
            text = stripMarkdownNoise(raw);
        } else if (looksHtml || contentType.contains("xml")) {
            text = stripBoilerplate(raw, source.url());
        } else {
            text = raw.strip();
        }

        if (text.isBlank()) {
            throw new IngestException("No textual content after boilerplate removal: " + source.url());
        }
        return List.of(new Document(text, Map.of("page", 1, "page_number", 1)));
    }

    /**
     * Keep main/article/markdown body text and drop nav, footer, script and style blocks.
     */
    static String stripBoilerplate(String html, String baseUri) {
        var document = Jsoup.parse(html, baseUri == null ? "" : baseUri);
        document.select("script, style, nav, footer, header, aside, noscript, iframe, svg, form").remove();
        Element main = firstPresent(document.selectFirst("article"),
                document.selectFirst("main"),
                document.selectFirst(".markdown-body"),
                document.selectFirst("#content"),
                document.selectFirst(".content"),
                document.body());
        String text = main == null ? document.text() : main.text();
        return collapseWhitespace(text);
    }

    static String stripMarkdownNoise(String markdown) {
        String withoutCode = markdown.replaceAll("(?s)```.*?```", " ");
        withoutCode = withoutCode.replaceAll("`([^`]*)`", "$1");
        withoutCode = withoutCode.replaceAll("(?m)^\\s{0,3}#{1,6}\\s*", "");
        withoutCode = withoutCode.replaceAll("\\[([^\\]]+)\\]\\([^)]*\\)", "$1");
        withoutCode = withoutCode.replaceAll("[*_>]{1,3}", "");
        return collapseWhitespace(withoutCode);
    }

    private static Element firstPresent(Element... elements) {
        for (Element element : elements) {
            if (element != null && !element.text().isBlank()) {
                return element;
            }
        }
        return null;
    }

    private static String collapseWhitespace(String text) {
        return text == null ? "" : text.replace('\u00a0', ' ').replaceAll("[ \\t\\x0B\\f\\r]+", " ")
                .replaceAll("\\n{3,}", "\n\n").strip();
    }
}
