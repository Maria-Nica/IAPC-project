package com.edupulse.ingestdynamic.ingestion;

public record DynamicIngestedDocument(
        String source,
        String sourceUrl,
        String docId,
        String checksum,
        int version,
        int chunks,
        String status,
        String error) {

    public static DynamicIngestedDocument ok(String source, String sourceUrl, String docId, String checksum,
                                             int version, int chunks) {
        return new DynamicIngestedDocument(source, sourceUrl, docId, checksum, version, chunks, "INGESTED", null);
    }

    public static DynamicIngestedDocument skipped(String source, String sourceUrl, String docId, String checksum,
                                                  int version, int chunks) {
        return new DynamicIngestedDocument(source, sourceUrl, docId, checksum, version, chunks, "SKIPPED", null);
    }

    public static DynamicIngestedDocument failed(String sourceUrl, String error) {
        return new DynamicIngestedDocument(null, sourceUrl, null, null, 0, 0, "FAILED", error);
    }
}
