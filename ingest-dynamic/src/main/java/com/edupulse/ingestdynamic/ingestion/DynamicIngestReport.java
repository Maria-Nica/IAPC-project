package com.edupulse.ingestdynamic.ingestion;

import java.util.List;

public record DynamicIngestReport(List<DynamicIngestedDocument> documents) {

    public DynamicIngestReport {
        documents = List.copyOf(documents);
    }

    public long successCount() {
        return documents.stream().filter(doc -> "INGESTED".equals(doc.status())).count();
    }

    public long failureCount() {
        return documents.stream().filter(doc -> "FAILED".equals(doc.status())).count();
    }
}
