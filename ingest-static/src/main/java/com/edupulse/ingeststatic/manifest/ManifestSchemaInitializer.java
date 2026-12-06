package com.edupulse.ingeststatic.manifest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Ensures the checksum manifest table exists even when the Postgres volume was created
 * before init-db/02-ingestion-manifest.sql was added.
 */
@Component
@ConditionalOnBean(JdbcTemplate.class)
public class ManifestSchemaInitializer {

    private static final Logger log = LoggerFactory.getLogger(ManifestSchemaInitializer.class);

    public ManifestSchemaInitializer(JdbcTemplate jdbc) {
        jdbc.execute("CREATE SCHEMA IF NOT EXISTS ingestion");
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS ingestion.static_document (
                    doc_id        TEXT PRIMARY KEY,
                    relative_path TEXT NOT NULL,
                    source        TEXT NOT NULL,
                    checksum      TEXT NOT NULL,
                    chunk_count   INTEGER NOT NULL CHECK (chunk_count >= 0),
                    version       INTEGER NOT NULL DEFAULT 1,
                    updated_at    TIMESTAMPTZ NOT NULL DEFAULT NOW()
                )
                """);
        log.info("Ensured ingestion.static_document manifest table exists");
    }
}
