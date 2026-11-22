package com.edupulse.ingeststatic.ingestion;

import com.edupulse.ingeststatic.config.IngestProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.pdf.PagePdfDocumentReader;
import org.springframework.ai.reader.pdf.config.PdfDocumentReaderConfig;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.core.io.FileSystemResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Reads PDFs from the resources directory, chunks them, and upserts them into Qdrant.
 * Re-ingesting a file writes the same point ids, so Qdrant replaces the previous chunks instead of duplicating them.
 */
@Service
public class PdfIngestionService {

    private static final Logger log = LoggerFactory.getLogger(PdfIngestionService.class);

    private final VectorStore vectorStore;
    private final IngestProperties properties;
    private final StaticChunkFactory chunks;
    private final Clock clock;

    public PdfIngestionService(VectorStore vectorStore, IngestProperties properties,
                               StaticChunkFactory chunks, Clock clock) {
        this.vectorStore = vectorStore;
        this.properties = properties;
        this.chunks = chunks;
        this.clock = clock;
    }

    public IngestReport ingestAll() {
        Path root = resourcesRoot();
        List<Path> pdfs;
        try (var walk = Files.walk(root)) {
            pdfs = walk.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".pdf"))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new IngestException("Could not read the resources directory");
        }
        if (pdfs.isEmpty()) {
            throw new IngestException("No PDF documents found in the resources directory");
        }
        log.info("Static ingestion starting: directory={} pdfs={}", root, pdfs.size());
        List<IngestedDocument> ingested = new ArrayList<>();
        for (Path pdf : pdfs) {
            ingested.add(ingestFile(root, pdf));
        }
        IngestReport report = new IngestReport(ingested);
        log.info("Static ingestion finished: documents={} chunks={}", report.documents().size(), report.chunkCount());
        return report;
    }

    public IngestedDocument ingestRelative(String relativePath) {
        Path root = resourcesRoot();
        return ingestFile(root, resolveInside(root, relativePath));
    }

    private IngestedDocument ingestFile(Path root, Path pdf) {
        String relativePath = root.relativize(pdf).toString().replace('\\', '/');
        byte[] content = readBytes(pdf);
        List<Document> pages = readPages(pdf);
        List<Document> documents = chunks.build(relativePath, content, pages, properties.version(), clock.instant());
        vectorStore.add(documents);
        Document first = documents.getFirst();
        String docId = String.valueOf(first.getMetadata().get("doc_id"));
        String checksum = String.valueOf(first.getMetadata().get("checksum"));
        String source = String.valueOf(first.getMetadata().get("source"));
        log.info("Ingested static PDF source={} relativePath={} docId={} version={} chunks={} checksum={}",
                source, relativePath, docId, properties.version(), documents.size(), checksum);
        return new IngestedDocument(source, relativePath, docId, checksum, properties.version(), documents.size());
    }

    private Path resourcesRoot() {
        Path root = Path.of(properties.resourcesDir()).toAbsolutePath().normalize();
        if (!Files.isDirectory(root)) {
            throw new IngestException("Resources directory does not exist");
        }
        return root;
    }

    static Path resolveInside(Path root, String relativePath) {
        if (relativePath == null || relativePath.isBlank()) {
            throw new IngestException("A PDF path is required");
        }
        Path rootAbs = root.toAbsolutePath().normalize();
        Path target = rootAbs.resolve(relativePath).normalize();
        if (!target.startsWith(rootAbs)) {
            throw new IngestException("Path is outside the resources directory");
        }
        if (!Files.isRegularFile(target)) {
            throw new IngestException("PDF not found: " + relativePath.replace('\\', '/'));
        }
        if (!target.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            throw new IngestException("Only PDF files can be ingested");
        }
        return target;
    }

    private static byte[] readBytes(Path pdf) {
        try {
            byte[] content = Files.readAllBytes(pdf);
            if (content.length == 0) {
                throw new IngestException("PDF is empty: " + pdf.getFileName());
            }
            return content;
        } catch (IOException e) {
            throw new IngestException("Could not read PDF " + pdf.getFileName());
        }
    }

    private static List<Document> readPages(Path pdf) {
        try {
            PagePdfDocumentReader reader = new PagePdfDocumentReader(
                    new FileSystemResource(pdf),
                    PdfDocumentReaderConfig.builder().withPagesPerDocument(1).build());
            return reader.read();
        } catch (IngestException e) {
            throw e;
        } catch (RuntimeException e) {
            log.warn("Rejected unreadable PDF source={}: {}", pdf.getFileName(), e.getClass().getSimpleName());
            throw new IngestException("Could not read PDF " + pdf.getFileName());
        }
    }
}
