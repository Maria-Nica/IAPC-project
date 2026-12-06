package com.edupulse.ingeststatic.controller;

import com.edupulse.ingeststatic.config.IngestProperties;
import com.edupulse.ingeststatic.ingestion.AtomicDocumentUpdater;
import com.edupulse.ingeststatic.ingestion.PdfIngestionService;
import com.edupulse.ingeststatic.ingestion.StaticChunkFactory;
import com.edupulse.ingeststatic.manifest.InMemoryDocumentManifest;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class IngestControllerTest {

    @TempDir
    Path resources;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        IngestProperties properties = new IngestProperties(resources.toString(), 80, 20, false, 1);
        AtomicDocumentUpdater updater = new AtomicDocumentUpdater(new NoOpVectorStore(), new InMemoryDocumentManifest());
        PdfIngestionService service = new PdfIngestionService(
                properties,
                new StaticChunkFactory(80, 20),
                updater,
                Clock.fixed(Instant.parse("2026-11-22T18:00:00Z"), ZoneOffset.UTC));
        mockMvc = MockMvcBuilders.standaloneSetup(new IngestController(service))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    void ingestsEveryPdfInTheResourcesDirectory() throws Exception {
        writeLongPdf(resources.resolve("owasp/cheatsheets/SQL_Injection_Prevention_Cheat_Sheet.pdf"));

        mockMvc.perform(post("/api/ingest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documents[0].source").value("SQL_Injection_Prevention_Cheat_Sheet.pdf"))
                .andExpect(jsonPath("$.documents[0].chunks").value(org.hamcrest.Matchers.greaterThanOrEqualTo(20)))
                .andExpect(jsonPath("$.documents[0].docId").isNotEmpty())
                .andExpect(jsonPath("$.documents[0].version").value(1))
                .andExpect(jsonPath("$.documents[0].status").value("CREATED"));
    }

    @Test
    void unknownFileReturns400() throws Exception {
        mockMvc.perform(post("/api/ingest").param("file", "owasp/missing.pdf").contentType(MediaType.TEXT_PLAIN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid document"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("PDF not found")));
    }

    private static void writeLongPdf(Path file) throws Exception {
        Files.createDirectories(file.getParent());
        try (PDDocument document = new PDDocument()) {
            for (int pageNumber = 0; pageNumber < 6; pageNumber++) {
                PDPage page = new PDPage();
                document.addPage(page);
                try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                    stream.beginText();
                    stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                    stream.setLeading(14);
                    stream.newLineAtOffset(40, 760);
                    for (int line = 0; line < 45; line++) {
                        stream.showText("Guidance " + (pageNumber * 45 + line)
                                + " says parameterized queries stop SQL injection in Spring Boot.");
                        stream.newLine();
                    }
                    stream.endText();
                }
            }
            document.save(file.toFile());
        }
    }

    private static final class NoOpVectorStore implements VectorStore {
        @Override
        public void add(List<Document> documents) {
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
