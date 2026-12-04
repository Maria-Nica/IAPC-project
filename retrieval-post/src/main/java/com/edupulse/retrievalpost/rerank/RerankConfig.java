package com.edupulse.retrievalpost.rerank;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

@Configuration
@EnableConfigurationProperties(RerankProperties.class)
public class RerankConfig {

    @Bean
    CrossEncoderReranker crossEncoderReranker(RerankProperties properties) {
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());
        requestFactory.setReadTimeout(Duration.ofSeconds(properties.timeoutSeconds()));

        RestClient restClient = RestClient.builder()
                .baseUrl(properties.url())
                .requestFactory(requestFactory)
                .build();

        return new CrossEncoderReranker(new TeiRerankerClient(restClient), properties.enabled(),
                properties.topN(), properties.topK(), properties.model() + "@" + properties.modelRevision());
    }
}
