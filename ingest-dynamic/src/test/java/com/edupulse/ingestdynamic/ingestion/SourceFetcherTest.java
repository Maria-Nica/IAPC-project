package com.edupulse.ingestdynamic.ingestion;

import com.edupulse.ingestdynamic.config.DynamicIngestProperties;
import com.edupulse.ingestdynamic.config.DynamicIngestProperties.ConfiguredSource;
import com.edupulse.ingestdynamic.config.DynamicIngestProperties.SourceType;
import org.junit.jupiter.api.Test;

import java.net.http.HttpClient;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SourceFetcherTest {

    @Test
    void rejectsDomainsOutsideTheAllowlist() {
        DynamicIngestProperties properties = new DynamicIngestProperties();
        properties.setAllowedDomains("owasp.org,github.com");
        SourceFetcher fetcher = new SourceFetcher(HttpClient.newHttpClient(), properties);

        IngestException error = assertThrows(IngestException.class, () -> fetcher.fetch(
                new ConfiguredSource(SourceType.WEB_PAGE, "https://evil.example/page", null, null, null)));
        assertTrue(error.getMessage().contains("allowlisted"));
    }
}
