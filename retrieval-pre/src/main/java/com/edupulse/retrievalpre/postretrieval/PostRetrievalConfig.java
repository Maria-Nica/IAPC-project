package com.edupulse.retrievalpre.postretrieval;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

@Configuration
@EnableConfigurationProperties(PostRetrievalProperties.class)
public class PostRetrievalConfig {

    @Bean
    RemotePostRetrievalProcessor remotePostRetrievalProcessor(PostRetrievalProperties properties,
                                                              LoadBalancerClient loadBalancer) {
        Duration timeout = Duration.ofSeconds(properties.timeoutSeconds());
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());
        requestFactory.setReadTimeout(timeout);

        RestClient restClient = RestClient.builder().requestFactory(requestFactory).build();

        return new RemotePostRetrievalProcessor(restClient, () -> {
            // Eureka gives the address of a running retrieval-post instance
            ServiceInstance instance = loadBalancer.choose(properties.serviceId());
            if (instance == null) {
                throw new IllegalStateException("No instance of " + properties.serviceId() + " in Eureka");
            }
            return instance.getUri();
        }, properties.enabled());
    }
}
