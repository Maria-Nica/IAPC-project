package com.edupulse.ingestdynamic.controller;

import com.edupulse.ingestdynamic.ingestion.DynamicIngestReport;
import com.edupulse.ingestdynamic.ingestion.DynamicIngestedDocument;
import com.edupulse.ingestdynamic.ingestion.DynamicIngestionService;
import com.edupulse.ingestdynamic.ingestion.IngestException;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DynamicIngestControllerTest {

    @Test
    void returnsMixedSuccessAndFailureWithoutFailingTheRequest() throws Exception {
        DynamicIngestionService service = new DynamicIngestionService(null, null, null, null, null, null, null) {
            @Override
            public DynamicIngestReport ingestConfigured(Integer explicitVersion) {
                return new DynamicIngestReport(List.of(
                        DynamicIngestedDocument.ok("SQL", "https://owasp.org/a", "sql", "abc", 1, 3),
                        DynamicIngestedDocument.failed("https://evil.example", "Domain is not allowlisted: evil.example")));
            }
        };

        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new DynamicIngestController(service))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();

        mockMvc.perform(post("/api/ingest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documents[0].status").value("INGESTED"))
                .andExpect(jsonPath("$.documents[0].sourceUrl").value("https://owasp.org/a"))
                .andExpect(jsonPath("$.documents[1].status").value("FAILED"));
    }

    @Test
    void emptyConfiguredBatchReturns400() throws Exception {
        DynamicIngestionService service = new DynamicIngestionService(null, null, null, null, null, null, null) {
            @Override
            public DynamicIngestReport ingestConfigured(Integer explicitVersion) {
                throw new IngestException("At least one source is required");
            }
        };

        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new DynamicIngestController(service))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();

        mockMvc.perform(post("/api/ingest").contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid ingest request"));
    }

    @Test
    void acceptsExplicitVersionQueryParameter() throws Exception {
        DynamicIngestionService service = new DynamicIngestionService(null, null, null, null, null, null, null) {
            @Override
            public DynamicIngestReport ingestConfigured(Integer explicitVersion) {
                return new DynamicIngestReport(List.of(
                        DynamicIngestedDocument.ok("Top10", "https://owasp.org/Top10", "owasp-top10", "abc",
                                explicitVersion == null ? 1 : explicitVersion, 2)));
            }
        };

        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new DynamicIngestController(service))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();

        mockMvc.perform(post("/api/ingest").param("version", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documents[0].version").value(3));
    }
}
