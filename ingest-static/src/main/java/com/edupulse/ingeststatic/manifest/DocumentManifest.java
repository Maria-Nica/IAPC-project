package com.edupulse.ingeststatic.manifest;

import java.util.Optional;

/**
 * Tracks the checksum and chunk count of each static document so unchanged files can be skipped
 * and replacements know which Qdrant point ids to remove.
 */
public interface DocumentManifest {

    Optional<DocumentManifestEntry> find(String docId);

    void save(DocumentManifestEntry entry);
}
