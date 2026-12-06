package com.edupulse.ingeststatic.manifest;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Process-local manifest used in unit tests and when JDBC is not configured.
 */
public class InMemoryDocumentManifest implements DocumentManifest {

    private final Map<String, DocumentManifestEntry> entries = new ConcurrentHashMap<>();

    @Override
    public Optional<DocumentManifestEntry> find(String docId) {
        return Optional.ofNullable(entries.get(docId));
    }

    @Override
    public void save(DocumentManifestEntry entry) {
        entries.put(entry.docId(), entry);
    }
}
