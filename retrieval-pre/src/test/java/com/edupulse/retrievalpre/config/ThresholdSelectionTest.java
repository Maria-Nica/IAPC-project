package com.edupulse.retrievalpre.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The threshold sent with a request replaces the configured one only for that request.
 */
class ThresholdSelectionTest {

    private final RetrievalAdvisorFactory factory =
            new RetrievalAdvisorFactory(null, new RagConfigData(20, 0.30), null, null);

    @Test
    void configuredThresholdIsUsedWhenNoneIsRequested() {
        assertThat(factory.effectiveThreshold(null)).isEqualTo(0.30);
    }

    @Test
    void requestedThresholdWins() {
        assertThat(factory.effectiveThreshold(0.55)).isEqualTo(0.55);
        assertThat(factory.effectiveThreshold(0.0)).isEqualTo(0.0);
    }
}
