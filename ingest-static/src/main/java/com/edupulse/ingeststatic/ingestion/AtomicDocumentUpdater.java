package com.edupulse.ingeststatic.ingestion;

import com.edupulse.ingeststatic.manifest.DocumentManifest;
import com.edupulse.ingeststatic.manifest.DocumentManifestEntry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Writes static chunks into Qdrant so that:
 * <ul>
 *   <li>an unchanged checksum is skipped,</li>
 *   <li>a changed file is replaced without leaving orphan chunk ids,</li>
 *   <li>a failure before the new copy is committed leaves the previous points intact.</li>
 * </ul>
 * Version stays at the configured value (1 for S1-T2). Staging point ids are used only while replacing.
 */
public class AtomicDocumentUpdater {

    private static final Logger log = LoggerFactory.getLogger(AtomicDocumentUpdater.class);

    private final VectorStore vectorStore;
    private final DocumentManifest manifest;

    public AtomicDocumentUpdater(VectorStore vectorStore, DocumentManifest manifest) {
        this.vectorStore = vectorStore;
        this.manifest = manifest;
    }

    public IngestedDocument write(String relativePath, List<Document> documents) {
        if (documents == null || documents.isEmpty()) {
            throw new IngestException("No chunks to store");
        }
        Document first = documents.getFirst();
        String docId = String.valueOf(first.getMetadata().get("doc_id"));
        String checksum = String.valueOf(first.getMetadata().get("checksum"));
        String source = String.valueOf(first.getMetadata().get("source"));
        int version = ((Number) first.getMetadata().get("version")).intValue();
        int chunkCount = documents.size();

        var existing = manifest.find(docId);
        if (existing.isPresent() && existing.get().checksum().equals(checksum)) {
            log.info("Skipping unchanged static PDF source={} relativePath={} docId={} checksum={}",
                    source, relativePath, docId, checksum);
            return IngestedDocument.of(source, relativePath, docId, checksum, version,
                    existing.get().chunkCount(), IngestStatus.SKIPPED);
        }

        if (existing.isEmpty()) {
            vectorStore.add(documents);
            manifest.save(new DocumentManifestEntry(docId, relativePath, source, checksum, chunkCount, version));
            log.info("Created static PDF source={} relativePath={} docId={} version={} chunks={} checksum={}",
                    source, relativePath, docId, version, chunkCount, checksum);
            return IngestedDocument.of(source, relativePath, docId, checksum, version, chunkCount, IngestStatus.CREATED);
        }

        return replaceAtomically(existing.get(), relativePath, documents);
    }

    private IngestedDocument replaceAtomically(DocumentManifestEntry existing, String relativePath,
                                               List<Document> documents) {
        Document first = documents.getFirst();
        String docId = existing.docId();
        String checksum = String.valueOf(first.getMetadata().get("checksum"));
        String source = String.valueOf(first.getMetadata().get("source"));
        int version = existing.version();
        int chunkCount = documents.size();
        String batchId = UUID.randomUUID().toString();

        List<Document> staging = toStaging(documents, batchId);
        List<String> stagingIds = staging.stream().map(Document::getId).toList();
        List<String> oldIds = pointIds(docId, version, existing.chunkCount());

        try {
            vectorStore.add(staging);
        } catch (RuntimeException e) {
            safeDelete(stagingIds);
            log.warn("Static update aborted before replacing source={} docId={}: previous version left intact",
                    source, docId);
            throw new IngestException("Could not stage the updated document; previous version left intact", e);
        }

        try {
            if (!oldIds.isEmpty()) {
                vectorStore.delete(oldIds);
            }
            vectorStore.add(documents);
            safeDelete(stagingIds);
            manifest.save(new DocumentManifestEntry(docId, relativePath, source, checksum, chunkCount, version));
            log.info("Updated static PDF source={} relativePath={} docId={} version={} chunks={} checksum={} previousChunks={}",
                    source, relativePath, docId, version, chunkCount, checksum, existing.chunkCount());
            return IngestedDocument.of(source, relativePath, docId, checksum, version, chunkCount, IngestStatus.UPDATED);
        } catch (RuntimeException e) {
            // Staging still holds the new content. Promote it to canonical ids when possible.
            try {
                vectorStore.add(documents);
                safeDelete(stagingIds);
                manifest.save(new DocumentManifestEntry(docId, relativePath, source, checksum, chunkCount, version));
                log.warn("Recovered static update for docId={} after a mid-replace failure", docId);
                return IngestedDocument.of(source, relativePath, docId, checksum, version, chunkCount, IngestStatus.UPDATED);
            } catch (RuntimeException recoveryError) {
                log.error("Static update failed for docId={}; staging points kept, manifest unchanged", docId);
                throw new IngestException(
                        "Could not finish replacing the document; staging chunks were kept for recovery", recoveryError);
            }
        }
    }

    static List<Document> toStaging(List<Document> documents, String batchId) {
        List<Document> staging = new ArrayList<>(documents.size());
        for (Document document : documents) {
            String docId = String.valueOf(document.getMetadata().get("doc_id"));
            int version = ((Number) document.getMetadata().get("version")).intValue();
            int chunkIndex = ((Number) document.getMetadata().get("chunk_index")).intValue();
            String stagingId = stagingPointId(docId, version, chunkIndex, batchId).toString();
            staging.add(new Document(stagingId, document.getText(), document.getMetadata()));
        }
        return staging;
    }

    static List<String> pointIds(String docId, int version, int chunkCount) {
        List<String> ids = new ArrayList<>(chunkCount);
        for (int i = 0; i < chunkCount; i++) {
            ids.add(StaticChunkFactory.pointId(docId, version, i).toString());
        }
        return ids;
    }

    static UUID stagingPointId(String docId, int version, int chunkIndex, String batchId) {
        String key = docId + "|stage|" + version + "|" + chunkIndex + "|" + batchId;
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
    }

    private void safeDelete(List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        try {
            vectorStore.delete(ids);
        } catch (RuntimeException e) {
            log.warn("Could not delete {} staged point(s): {}", ids.size(), e.getClass().getSimpleName());
        }
    }
}
