package com.edupulse.ingeststatic.ingestion;

import com.knuddels.jtokkit.Encodings;
import com.knuddels.jtokkit.api.Encoding;
import com.knuddels.jtokkit.api.EncodingType;
import com.knuddels.jtokkit.api.IntArrayList;
import org.springframework.ai.document.Document;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Splits PDF pages into overlapping chunks and stamps the shared metadata contract
 * from docs/metadata-schema.md. Point ids are a deterministic UUID of doc_id + version + chunk_index,
 * so ingesting the same file again overwrites the same Qdrant points.
 *
 * Spring AI 2.0.0 {@code TokenTextSplitter} has no overlap setting, so the overlap is applied
 * with the same cl100k tokenizer that splitter uses.
 */
public class StaticChunkFactory {

    private static final Encoding ENCODING = Encodings.newLazyEncodingRegistry()
            .getEncoding(EncodingType.CL100K_BASE);
    private static final int MAX_CHUNKS = 10_000;
    private static final int MIN_CHUNK_LENGTH = 5;

    private final int chunkSize;
    private final int chunkOverlap;

    public StaticChunkFactory(int chunkSize, int chunkOverlap) {
        if (chunkSize <= 0) {
            throw new IngestException("chunk size must be positive");
        }
        if (chunkOverlap < 0 || chunkOverlap >= chunkSize) {
            throw new IngestException("chunk overlap must be zero or more and smaller than the chunk size");
        }
        this.chunkSize = chunkSize;
        this.chunkOverlap = chunkOverlap;
    }

    public List<Document> build(String relativePath, byte[] content, List<Document> pages, int version, Instant validFrom) {
        if (relativePath == null || relativePath.isBlank()) {
            throw new IngestException("A document path is required");
        }
        if (content == null || content.length == 0) {
            throw new IngestException("PDF is empty");
        }
        if (pages == null || pages.isEmpty()) {
            throw new IngestException("PDF produced no text");
        }

        String normalizedPath = relativePath.replace('\\', '/');
        String docId = sha256(normalizedPath.getBytes(StandardCharsets.UTF_8));
        String checksum = sha256(content);
        String source = sourceName(normalizedPath);
        String validFromText = validFrom.truncatedTo(ChronoUnit.SECONDS).toString();

        List<Document> split = splitPages(pages);
        List<Document> chunks = new ArrayList<>();
        for (Document piece : split) {
            String text = piece.getText();
            if (text == null || text.isBlank()) {
                continue;
            }
            int chunkIndex = chunks.size();
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("doc_id", docId);
            metadata.put("version", version);
            metadata.put("source", source);
            metadata.put("page", pageNumber(piece));
            metadata.put("chunk_index", chunkIndex);
            metadata.put("checksum", checksum);
            metadata.put("is_latest", "true");
            metadata.put("valid_from", validFromText);
            String pointId = pointId(docId, version, chunkIndex).toString();
            chunks.add(new Document(pointId, text, metadata));
        }
        if (chunks.isEmpty()) {
            throw new IngestException("PDF produced no text chunks: " + source);
        }
        return chunks;
    }

    /**
     * Stable document id: SHA-256 of the path relative to the resources folder.
     */
    public static String docIdFor(String relativePath) {
        String normalizedPath = relativePath.replace('\\', '/');
        return sha256(normalizedPath.getBytes(StandardCharsets.UTF_8));
    }

    public static UUID pointId(String docId, int version, int chunkIndex) {
        String key = docId + "|" + version + "|" + chunkIndex;
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
    }

    private List<Document> splitPages(List<Document> pages) {
        List<Document> pieces = new ArrayList<>();
        for (Document page : pages) {
            String text = page.getText();
            if (text == null || text.isBlank()) {
                continue;
            }
            IntArrayList tokens = ENCODING.encode(text);
            if (tokens.size() <= chunkSize) {
                addPiece(pieces, text, page);
                continue;
            }
            int start = 0;
            while (start < tokens.size() && pieces.size() < MAX_CHUNKS) {
                int end = Math.min(start + chunkSize, tokens.size());
                addPiece(pieces, ENCODING.decode(slice(tokens, start, end)), page);
                if (end >= tokens.size()) {
                    break;
                }
                int next = end - chunkOverlap;
                if (next <= start) {
                    break;
                }
                start = next;
            }
        }
        return pieces;
    }

    private static void addPiece(List<Document> pieces, String text, Document page) {
        if (text != null && text.strip().length() >= MIN_CHUNK_LENGTH && pieces.size() < MAX_CHUNKS) {
            pieces.add(new Document(text, page.getMetadata()));
        }
    }

    private static IntArrayList slice(IntArrayList tokens, int start, int end) {
        IntArrayList slice = new IntArrayList(end - start);
        for (int i = start; i < end; i++) {
            slice.add(tokens.get(i));
        }
        return slice;
    }

    static int pageNumber(Document piece) {
        Object value = piece.getMetadata().get("page_number");
        if (value == null) {
            value = piece.getMetadata().get("page");
        }
        if (value == null) {
            return 1;
        }
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(value.toString().trim());
        } catch (NumberFormatException e) {
            throw new IngestException("PDF page number is not an integer");
        }
    }

    private static String sourceName(String normalizedPath) {
        int slash = normalizedPath.lastIndexOf('/');
        return slash < 0 ? normalizedPath : normalizedPath.substring(slash + 1);
    }

    static String sha256(byte[] bytes) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
