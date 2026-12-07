package com.edupulse.ingestdynamic.controller;

import com.edupulse.ingestdynamic.ingestion.DynamicIngestReport;
import com.edupulse.ingestdynamic.ingestion.DynamicIngestionService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DynamicIngestController {

    private final DynamicIngestionService ingestionService;

    public DynamicIngestController(DynamicIngestionService ingestionService) {
        this.ingestionService = ingestionService;
    }

    /**
     * Ingest configured remote sources, or the sources from the JSON body when provided.
     * Optional {@code version} sets an explicit next version for sources that do not carry their own.
     * Individual source failures are returned in the report and do not fail the whole request.
     */
    @PostMapping("/api/ingest")
    public DynamicIngestReport ingest(@RequestParam(required = false) Integer version,
                                      @RequestBody(required = false) IngestRequest request) {
        if (request == null || request.sources() == null || request.sources().isEmpty()) {
            return ingestionService.ingestConfigured(version);
        }
        return ingestionService.ingest(request.sources(), version);
    }
}
