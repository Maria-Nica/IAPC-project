package com.edupulse.retrievalpre.query;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Query normalization settings, bound from "app.query.normalization".
 *
 * @param stripPolitePrefixes remove conversational openers such as "please" or "can you tell me"
 * @param trimQuestionMark    remove trailing question marks
 * @param maxLength           longer queries are not normalized, which bounds the regex work per request
 */
@ConfigurationProperties(prefix = "app.query.normalization")
public record NormalizationProperties(boolean stripPolitePrefixes, boolean trimQuestionMark, int maxLength) {

    public NormalizationProperties {
        if (maxLength <= 0) {
            maxLength = 2000;
        }
    }
}
