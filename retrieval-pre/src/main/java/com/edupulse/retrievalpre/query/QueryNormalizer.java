package com.edupulse.retrievalpre.query;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.rag.Query;
import org.springframework.ai.rag.preretrieval.query.transformation.QueryTransformer;
import org.springframework.stereotype.Component;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Story 3, Task 2: cleans the user question before it is used for the vector search.
 * <p>
 * The rules are precompiled once and applied in a fixed order:
 * <ol>
 *     <li>collapse repeated whitespace and trim,</li>
 *     <li>strip polite prefixes ("please", "can you", "tell me", ...), repeated until none is left,</li>
 *     <li>trim trailing question marks.</li>
 * </ol>
 * The result is idempotent: normalizing an already normalized query does not change it.
 * The patterns contain no nested quantifiers, and queries longer than {@code maxLength} are not
 * normalized at all, so a crafted input cannot make the regex work explode (ReDoS).
 */
@Component
public class QueryNormalizer implements QueryTransformer {

    private static final Logger log = LoggerFactory.getLogger(QueryNormalizer.class);
    private static final int MAX_LOGGED_LENGTH = 200;

    // Rule 1: any run of whitespace becomes a single space
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    // Rule 2: a polite opener at the start, followed by optional punctuation ("Please, ...", "Can you: ...")
    private static final Pattern POLITE_PREFIX = Pattern.compile(
            "^(?:please|pls|kindly|can you|could you|would you|will you|tell me"
                    + "|i want to know|i would like to know|i'd like to know)\\b[\\s,.:;!-]*",
            Pattern.CASE_INSENSITIVE);

    // Rule 3: trailing question marks, with any spaces between them
    private static final Pattern TRAILING_QUESTION_MARKS = Pattern.compile("[\\s?]+$");

    private final NormalizationProperties properties;

    public QueryNormalizer(NormalizationProperties properties) {
        this.properties = properties;
    }

    @Override
    public Query transform(Query query) {
        String original = query.text();
        String normalized = normalize(original);
        log.info("Query normalized: original='{}' normalized='{}'", forLog(original), forLog(normalized));
        return query.mutate().text(normalized).build();
    }

    /**
     * @return the cleaned question; the original (trimmed) text when cleaning would leave nothing
     */
    public String normalize(String text) {
        if (text == null || text.isBlank()) {
            return text;
        }
        if (text.length() > properties.maxLength()) {
            log.warn("Query not normalized: length {} is above the limit of {}", text.length(), properties.maxLength());
            return text.strip();
        }

        String result = WHITESPACE.matcher(text).replaceAll(" ").strip();

        if (properties.stripPolitePrefixes()) {
            result = stripPolitePrefixes(result);
        }
        if (properties.trimQuestionMark()) {
            result = TRAILING_QUESTION_MARKS.matcher(result).replaceAll("");
        }

        // Never send an empty search, e.g. for "Please?"
        return result.isBlank() ? WHITESPACE.matcher(text).replaceAll(" ").strip() : result;
    }

    // "Please, can you tell me ..." has several openers, so the rule repeats until none is left
    private static String stripPolitePrefixes(String text) {
        String result = text;
        Matcher matcher = POLITE_PREFIX.matcher(result);
        while (matcher.lookingAt() && matcher.end() > 0) {
            result = result.substring(matcher.end());
            matcher = POLITE_PREFIX.matcher(result);
        }
        return result;
    }

    // User input is written to the log on a single line and truncated, to prevent log injection
    private static String forLog(String text) {
        if (text == null) {
            return "";
        }
        String singleLine = text.replaceAll("[\\r\\n\\t]", " ");
        return singleLine.length() > MAX_LOGGED_LENGTH
                ? singleLine.substring(0, MAX_LOGGED_LENGTH) + "..."
                : singleLine;
    }
}
