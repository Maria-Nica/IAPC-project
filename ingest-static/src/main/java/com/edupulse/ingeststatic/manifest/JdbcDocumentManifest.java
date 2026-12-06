package com.edupulse.ingeststatic.manifest;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Optional;

/**
 * Postgres-backed manifest in schema {@code ingestion}.
 */
public class JdbcDocumentManifest implements DocumentManifest {

    private final JdbcTemplate jdbc;

    public JdbcDocumentManifest(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<DocumentManifestEntry> find(String docId) {
        var rows = jdbc.query(
                """
                SELECT doc_id, relative_path, source, checksum, chunk_count, version
                FROM ingestion.static_document
                WHERE doc_id = ?
                """,
                (rs, rowNum) -> new DocumentManifestEntry(
                        rs.getString("doc_id"),
                        rs.getString("relative_path"),
                        rs.getString("source"),
                        rs.getString("checksum"),
                        rs.getInt("chunk_count"),
                        rs.getInt("version")),
                docId);
        return rows.stream().findFirst();
    }

    @Override
    public void save(DocumentManifestEntry entry) {
        jdbc.update(
                """
                INSERT INTO ingestion.static_document
                    (doc_id, relative_path, source, checksum, chunk_count, version, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, NOW())
                ON CONFLICT (doc_id) DO UPDATE SET
                    relative_path = EXCLUDED.relative_path,
                    source = EXCLUDED.source,
                    checksum = EXCLUDED.checksum,
                    chunk_count = EXCLUDED.chunk_count,
                    version = EXCLUDED.version,
                    updated_at = NOW()
                """,
                entry.docId(),
                entry.relativePath(),
                entry.source(),
                entry.checksum(),
                entry.chunkCount(),
                entry.version());
    }
}
