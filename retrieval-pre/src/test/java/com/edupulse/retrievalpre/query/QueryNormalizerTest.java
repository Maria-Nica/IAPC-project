package com.edupulse.retrievalpre.query;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.rag.Query;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.time.Duration;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/**
 * Story 3, Task 2: query normalization.
 * Covers the acceptance criteria: the table of normalization cases, idempotence,
 * the ReDoS time limit and the original query in the logs.
 */
@ExtendWith(OutputCaptureExtension.class)
class QueryNormalizerTest {

    // Adversarial inputs must be processed within this limit (ReDoS check)
    private static final Duration REDOS_TIME_LIMIT = Duration.ofMillis(500);
    private static final int MAX_LENGTH = 2000;

    private final QueryNormalizer normalizer =
            new QueryNormalizer(new NormalizationProperties(true, true, MAX_LENGTH));

    // ---------- Table of normalization cases (input -> expected) ----------

    static Stream<Arguments> normalizationCases() {
        return Stream.of(
                // polite prefixes
                Arguments.of("Please, how do I prevent SQL injection?", "how do I prevent SQL injection"),
                Arguments.of("Can you tell me what XSS is??", "what XSS is"),
                Arguments.of("could you explain CSRF ?", "explain CSRF"),
                Arguments.of("PLEASE tell me about broken access control", "about broken access control"),
                Arguments.of("kindly describe the OWASP Top 10.", "describe the OWASP Top 10."),
                Arguments.of("Would you list injection flaws ? ? ?", "list injection flaws"),
                Arguments.of("pls what is CORS?", "what is CORS"),
                Arguments.of("I would like to know how JWT works?", "how JWT works"),
                Arguments.of("i'd like to know what ASVS is?", "what ASVS is"),
                Arguments.of("Please: what is path traversal?", "what is path traversal"),
                Arguments.of("Tell me, please, what is XXE?", "what is XXE"),
                // whitespace
                Arguments.of("  Please,   explain   clickjacking?  ", "explain clickjacking"),
                Arguments.of("will you\tlist\nSQL injection defenses?", "list SQL injection defenses"),
                // only the trailing question mark is removed
                Arguments.of("What is SSRF?", "What is SSRF"),
                Arguments.of("Is HTTPS required?", "Is HTTPS required"),
                Arguments.of("What does the ? mean in a URL", "What does the ? mean in a URL"),
                // nothing to remove: the query passes through unchanged
                Arguments.of("how to store passwords", "how to store passwords"),
                // word boundaries: "pleased" is not the prefix "please"
                Arguments.of("pleased to know XSS?", "pleased to know XSS"));
    }

    @ParameterizedTest(name = "[{index}] \"{0}\" -> \"{1}\"")
    @MethodSource("normalizationCases")
    void normalizesQueries(String input, String expected) {
        assertThat(normalizer.normalize(input)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "[{index}] idempotent: \"{0}\"")
    @MethodSource("normalizationCases")
    void normalizationIsIdempotent(String input, String ignoredExpected) {
        String once = normalizer.normalize(input);
        assertThat(normalizer.normalize(once)).isEqualTo(once);
    }

    // ---------- Edge cases (failure paths) ----------

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void blankQueryIsReturnedUnchanged(String input) {
        assertThat(normalizer.normalize(input)).isEqualTo(input);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Please?", "Can you?", "  ??  "})
    void queryIsNeverNormalizedToNothing(String input) {
        String normalized = normalizer.normalize(input);

        assertThat(normalized).isNotBlank();
        assertThat(normalized).isEqualTo(input.strip());
    }

    @Test
    void queryAboveTheLengthLimitIsNotNormalized() {
        String tooLong = "Please " + "a".repeat(MAX_LENGTH) + "?";

        assertThat(normalizer.normalize(tooLong)).isEqualTo(tooLong);
    }

    @Test
    void rulesCanBeTurnedOff() {
        QueryNormalizer disabled = new QueryNormalizer(new NormalizationProperties(false, false, MAX_LENGTH));

        assertThat(disabled.normalize("Please,  what is XSS??")).isEqualTo("Please, what is XSS??");
    }

    // ---------- ReDoS: adversarial inputs finish under the time limit ----------

    static Stream<String> adversarialInputs() {
        return Stream.of(
                "please ".repeat(280) + "x",                  // many polite prefixes in a row
                "a" + " ?".repeat(990) + "a",                 // long run of "? " that does not end the query
                " ".repeat(1990) + "x",                       // long whitespace run
                "can you ".repeat(240) + "?".repeat(50),      // prefixes followed by question marks
                "?".repeat(MAX_LENGTH),                       // only question marks, at the limit
                "please ".repeat(20_000));                    // far above the limit: skipped quickly
    }

    @ParameterizedTest(name = "[{index}] adversarial input")
    @MethodSource("adversarialInputs")
    void adversarialInputFinishesUnderTheTimeLimit(String input) {
        assertTimeoutPreemptively(REDOS_TIME_LIMIT, () -> normalizer.normalize(input));
    }

    // ---------- The original query is preserved in the logs ----------

    @Test
    void originalQueryIsLogged(CapturedOutput output) {
        Query result = normalizer.transform(new Query("Please, what is XSS?"));

        assertThat(result.text()).isEqualTo("what is XSS");
        assertThat(output).contains("original='Please, what is XSS?'");
        assertThat(output).contains("normalized='what is XSS'");
    }
}
