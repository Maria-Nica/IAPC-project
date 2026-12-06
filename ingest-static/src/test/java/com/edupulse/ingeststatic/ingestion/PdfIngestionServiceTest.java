package com.edupulse.ingeststatic.ingestion;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.edupulse.ingeststatic.config.IngestProperties;
import com.edupulse.ingeststatic.manifest.InMemoryDocumentManifest;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PdfIngestionServiceTest {

    @TempDir
    Path resources;

    @Test
    void createsThenSkipsUnchangedAndUpdatesWhenBytesChange() throws IOException {
        Path pdf = resources.resolve("owasp/top10/owasp-top10-2021.pdf");
        writePdf(pdf, "Broken access control is the first risk in the OWASP Top 10.");
        MapBackedVectorStore store = new MapBackedVectorStore();
        PdfIngestionService service = service(store, 800, 100);

        Logger logger = (Logger) LoggerFactory.getLogger(AtomicDocumentUpdater.class);
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
        try {
            IngestedDocument created = service.ingestRelative("owasp/top10/owasp-top10-2021.pdf");
            IngestedDocument skipped = service.ingestRelative("owasp/top10/owasp-top10-2021.pdf");

            assertEquals(IngestStatus.CREATED, created.status());
            assertEquals(IngestStatus.SKIPPED, skipped.status());
            assertEquals(created.docId(), skipped.docId());
            assertEquals(created.checksum(), skipped.checksum());
            assertEquals(1, store.addBatches.size());

            writePdf(pdf, "Broken access control changed in a later OWASP edition with more detail.");
            IngestedDocument updated = service.ingestRelative("owasp/top10/owasp-top10-2021.pdf");

            assertEquals(IngestStatus.UPDATED, updated.status());
            assertTrue(!updated.checksum().equals(created.checksum()));
            assertEquals("true", store.points.values().iterator().next().getMetadata().get("is_latest"));
            assertTrue(logs.list.stream().anyMatch(event ->
                    event.getFormattedMessage().contains("Skipping unchanged")
                            || event.getFormattedMessage().contains("Updated static PDF")));
            assertTrue(logs.list.stream().noneMatch(event ->
                    event.getFormattedMessage().toLowerCase().contains("api-key")
                            || event.getFormattedMessage().contains("sk-")));
        } finally {
            logger.detachAppender(logs);
        }
    }

    @Test
    void rejectsMissingFilesPathEscapeAndUnreadablePdfs() throws IOException {
        PdfIngestionService service = service(new MapBackedVectorStore(), 800, 100);
        Files.writeString(resources.resolve("notes.txt"), "not a pdf");
        writePdf(resources.resolve("blank.pdf"), "");

        IngestException missing = assertThrows(IngestException.class, () -> service.ingestRelative("missing.pdf"));
        assertTrue(missing.getMessage().contains("PDF not found"));

        IngestException escape = assertThrows(IngestException.class, () -> service.ingestRelative("../secrets.env"));
        assertTrue(escape.getMessage().contains("outside the resources directory"));

        IngestException notPdf = assertThrows(IngestException.class, () -> service.ingestRelative("notes.txt"));
        assertTrue(notPdf.getMessage().contains("Only PDF"));

        IngestException blank = assertThrows(IngestException.class, () -> service.ingestRelative("blank.pdf"));
        assertTrue(blank.getMessage().contains("no text"));
    }

    private PdfIngestionService service(VectorStore store, int chunkSize, int overlap) {
        IngestProperties properties = new IngestProperties(resources.toString(), chunkSize, overlap, false, 1);
        AtomicDocumentUpdater updater = new AtomicDocumentUpdater(store, new InMemoryDocumentManifest());
        return new PdfIngestionService(
                properties,
                new StaticChunkFactory(chunkSize, overlap),
                updater,
                Clock.fixed(Instant.parse("2026-11-22T18:00:00Z"), ZoneOffset.UTC));
    }

    private static void writePdf(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage();
            document.addPage(page);
            if (!text.isBlank()) {
                try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                    stream.beginText();
                    stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    stream.newLineAtOffset(50, 700);
                    stream.showText(text);
                    stream.endText();
                }
            }
            document.save(file.toFile());
        }
    }

    private static final class MapBackedVectorStore implements VectorStore {
        private final Map<String, Document> points = new LinkedHashMap<>();
        private final List<List<Document>> addBatches = new ArrayList<>();

        @Override
        public void add(List<Document> documents) {
            addBatches.add(List.copyOf(documents));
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
    }
}
