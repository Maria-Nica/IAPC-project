package com.edupulse.ingeststatic.ingestion;

/**
 * A static document could not be ingested because the request or the file is invalid.
 * Callers map this to HTTP 400. It is not used for vector-store or embedding failures.
 */
public class IngestException extends RuntimeException {

    public IngestException(String message) {
        super(message);
    }

    public IngestException(String message, Throwable cause) {
        super(message, cause);
    }
}
