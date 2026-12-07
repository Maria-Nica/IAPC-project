package com.edupulse.ingestdynamic.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Binds "app.ingest.sources" the same way as at startup, so a source list that cannot be read from
 * application.yaml fails here instead of when the container starts.
 */
class DynamicIngestPropertiesBindingTest {

    @Test
    void sourcesFromConfigurationAreBound() {
        Binder binder = new Binder(new MapConfigurationPropertySource(Map.of(
                "app.ingest.sources[0].type", "WEB_PAGE",
                "app.ingest.sources[0].url", "https://cheatsheetseries.owasp.org/x.html",
                "app.ingest.sources[0].doc-id", "owasp-x",
                "app.ingest.sources[0].name", "X",
                "app.ingest.sources[1].type", "REMOTE_PDF",
                "app.ingest.sources[1].url", "https://github.com/y.pdf",
                "app.ingest.sources[1].doc-id", "owasp-y",
                "app.ingest.sources[1].name", "Y",
                "app.ingest.sources[1].version", "2")));

        DynamicIngestProperties properties = binder.bind("app.ingest", DynamicIngestProperties.class).get();

        assertThat(properties.getSources()).hasSize(2);
        assertThat(properties.getSources().get(0).docId()).isEqualTo("owasp-x");
        assertThat(properties.getSources().get(0).version()).isNull();
        assertThat(properties.getSources().get(1).type()).isEqualTo(DynamicIngestProperties.SourceType.REMOTE_PDF);
        assertThat(properties.getSources().get(1).version()).isEqualTo(2);
    }
}
