package com.edupulse.retrievalpre.controller;

import com.edupulse.retrievalpre.filter.FilterProperties;
import com.edupulse.retrievalpre.filter.SafeFilterParser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Checks the optional "threshold" parameter: valid values are accepted, invalid ones get 400
 * before any call to the LLM or the vector store.
 */
class ComplianceQAControllerThresholdTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        SafeFilterParser parser = new SafeFilterParser(new FilterProperties(
                List.of("doc_id", "source", "version", "is_latest", "page"),
                List.of("eq", "ne", "in", "gt", "gte", "lt", "lte")));

        mockMvc = MockMvcBuilders
                .standaloneSetup(new ComplianceQAController(null, null, parser))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.5", "-0.1", "abc", "NaN"})
    void invalidThresholdReturns400(String threshold) throws Exception {
        mockMvc.perform(post("/api/compliance/ask")
                        .param("threshold", threshold)
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("What is XSS?"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid threshold"))
                .andExpect(jsonPath("$.detail").value(containsString(threshold)))
                .andExpect(jsonPath("$.validRange").value("0.0 - 1.0"))
                .andExpect(jsonPath("$.example").value("0.30"));
    }

    @Test
    void missingOrBlankThresholdMeansConfiguredValue() {
        assertThat(ComplianceQAController.parseThreshold(null)).isNull();
        assertThat(ComplianceQAController.parseThreshold("  ")).isNull();
    }

    @Test
    void validThresholdsAreAccepted() {
        assertThat(ComplianceQAController.parseThreshold("0")).isEqualTo(0.0);
        assertThat(ComplianceQAController.parseThreshold(" 0.45 ")).isEqualTo(0.45);
        assertThat(ComplianceQAController.parseThreshold("1")).isEqualTo(1.0);
    }

    @Test
    void outOfRangeThresholdIsRejected() {
        assertThatThrownBy(() -> ComplianceQAController.parseThreshold("1.01"))
                .isInstanceOf(InvalidThresholdException.class)
                .hasMessageContaining("between 0 and 1");
    }
}
