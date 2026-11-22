package com.edupulse.ingeststatic.config;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QdrantCollectionOwnershipTest {

    @Test
    void acceptsResponsibilityForCreatingTheCollection() {
        assertDoesNotThrow(() -> new QdrantCollectionOwnership(true, "edupulse_rag"));
    }

    @Test
    void rejectsStartupWhenThisServiceWouldNotCreateTheCollection() {
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> new QdrantCollectionOwnership(false, "edupulse_rag"));
        assertTrue(error.getMessage().contains("initialize-schema must be true"));
    }

    @Test
    void applicationYamlTurnsSchemaInitializationOn() throws Exception {
        String yaml = Files.readString(Path.of("src/main/resources/application.yaml"));
        assertTrue(yaml.contains("initialize-schema: true"));
        assertTrue(yaml.contains("https://api.openai.com/v1"));
        assertTrue(!yaml.contains("sk-"));
    }
}
