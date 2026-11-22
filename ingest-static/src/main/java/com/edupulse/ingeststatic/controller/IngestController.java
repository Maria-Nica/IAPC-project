package com.edupulse.ingeststatic.controller;

import com.edupulse.ingeststatic.ingestion.IngestReport;
import com.edupulse.ingeststatic.ingestion.IngestedDocument;
import com.edupulse.ingeststatic.ingestion.PdfIngestionService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class IngestController {

    private final PdfIngestionService ingestionService;

    public IngestController(PdfIngestionService ingestionService) {
        this.ingestionService = ingestionService;
    }

    /**
     * Ingest every PDF under the resources directory, or one file when {@code file} is a relative path.
     */
    @PostMapping("/api/ingest")
    public IngestReport ingest(@RequestParam(required = false) String file) {
        if (file == null || file.isBlank()) {
            return ingestionService.ingestAll();
        }
        IngestedDocument ingested = ingestionService.ingestRelative(file);
        return new IngestReport(List.of(ingested));
    }
}
