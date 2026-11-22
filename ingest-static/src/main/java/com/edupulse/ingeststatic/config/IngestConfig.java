package com.edupulse.ingeststatic.config;

import com.edupulse.ingeststatic.ingestion.StaticChunkFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
@EnableConfigurationProperties(IngestProperties.class)
public class IngestConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    StaticChunkFactory staticChunkFactory(IngestProperties properties) {
        return new StaticChunkFactory(properties.chunkSize(), properties.chunkOverlap());
    }
}
