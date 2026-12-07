package com.edupulse.ingestdynamic.ingestion;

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
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Chunks remote content and stamps the shared metadata contract, including source_url and fetched_at.
 */
public class DynamicChunkFactory {

    private static final Encoding ENCODING = Encodings.newLazyEncodingRegistry()
            .getEncoding(EncodingType.CL100K_BASE);
    private static final int MAX_CHUNKS = 10_000;
    private static final int MIN_CHUNK_LENGTH = 5;

    private final int chunkSize;
    private final int chunkOverlap;

    public DynamicChunkFactory(int chunkSize, int chunkOverlap) {
        if (chunkSize <= 0) {
            throw new IngestException("chunk size must be positive");
        }
        if (chunkOverlap < 0 || chunkOverlap >= chunkSize) {
            throw new IngestException("chunk overlap must be zero or more and smaller than the chunk size");
        }
        this.chunkSize = chunkSize;
        this.chunkOverlap = chunkOverlap;
    }

    public List<Document> build(FetchedSource source, List<Document> pages, int version, Instant fetchedAt) {
        if (pages == null || pages.isEmpty()) {
            throw new IngestException("Source produced no text: " + source.url());
        }
        String docId = resolveDocId(source);
        String checksum = sha256(source.content());
        String validFrom = fetchedAt.truncatedTo(ChronoUnit.SECONDS).toString();
        String fetchedAtText = validFrom;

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
            metadata.put("source", source.name());
            metadata.put("page", pageNumber(piece));
            metadata.put("chunk_index", chunkIndex);
            metadata.put("checksum", checksum);
            metadata.put("is_latest", "true");
            metadata.put("valid_from", validFrom);
            metadata.put("source_url", source.url());
            metadata.put("fetched_at", fetchedAtText);
            chunks.add(new Document(pointId(docId, version, chunkIndex).toString(), text, metadata));
        }
        if (chunks.isEmpty()) {
            throw new IngestException("Source produced no text chunks: " + source.url());
        }
        return chunks;
    }

    public static String resolveDocId(FetchedSource source) {
        if (source.docId() != null && !source.docId().isBlank()) {
            return slug(source.docId());
        }
        return sha256(normalizeUrl(source.url()).getBytes(StandardCharsets.UTF_8));
    }

    public static String slug(String value) {
        return value.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
    }

    public static String normalizeUrl(String url) {
        return url.trim().replaceAll("/+$", "").toLowerCase(Locale.ROOT);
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
            return 1;
        }
    }

    public static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
