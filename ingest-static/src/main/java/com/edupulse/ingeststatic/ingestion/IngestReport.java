package com.edupulse.ingeststatic.ingestion;

import java.util.List;

public record IngestReport(List<IngestedDocument> documents) {

    public IngestReport {
        documents = List.copyOf(documents);
    }

    public int chunkCount() {
        return documents.stream().mapToInt(IngestedDocument::chunks).sum();
    }
}
