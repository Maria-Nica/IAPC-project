package com.edupulse.ingestdynamic.config;

import com.edupulse.ingestdynamic.ingestion.DynamicChunkFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;

@Configuration
@EnableConfigurationProperties(DynamicIngestProperties.class)
public class DynamicIngestConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    HttpClient httpClient() {
        return HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Bean
    DynamicChunkFactory dynamicChunkFactory(DynamicIngestProperties properties) {
        return new DynamicChunkFactory(properties.getChunkSize(), properties.getChunkOverlap());
    }
}
