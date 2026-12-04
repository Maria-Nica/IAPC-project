package com.edupulse.retrievalpre.postretrieval;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings for calling retrieval-post (Story 4), bound from "app.post-retrieval".
 *
 * @param enabled        false skips the call and keeps the retrieved chunks as they are
 * @param serviceId      the name retrieval-post is registered with in Eureka
 * @param timeoutSeconds how long to wait for retrieval-post before falling back to the original order
 */
@ConfigurationProperties(prefix = "app.post-retrieval")
public record PostRetrievalProperties(boolean enabled, String serviceId, int timeoutSeconds) {

    public PostRetrievalProperties {
        serviceId = (serviceId == null || serviceId.isBlank()) ? "retrieval-post" : serviceId;
        timeoutSeconds = timeoutSeconds <= 0 ? 15 : timeoutSeconds;
    }
}
