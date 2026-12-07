package com.edupulse.retrievalpre.controller;

import com.edupulse.retrievalpre.config.RetrievalAdvisorFactory;
import com.edupulse.retrievalpre.filter.LatestVersionFilter;
import com.edupulse.retrievalpre.filter.SafeFilterParser;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/compliance")
public class ComplianceQAController {

    private static final String SYSTEM_PROMPT = """
            You are a web application security compliance assistant based on official OWASP guidance.
            Provide clear and concise answers, prevention steps and recommendations.
            Use ONLY the provided CONTEXT. If the answer is not in the CONTEXT, say "I don't know".
            Each CONTEXT passage starts with a header like [source:filename.pdf, version:1, page:12].
            Cite every source you use by copying the header values exactly, e.g. [source:filename.pdf, version:1, page:12].
            """;

    private final ChatClient chatClient;
    private final RetrievalAdvisorFactory advisorFactory;
    private final SafeFilterParser filterParser;

    public ComplianceQAController(ChatClient chatClient, RetrievalAdvisorFactory advisorFactory,
                                  SafeFilterParser filterParser) {
        this.chatClient = chatClient;
        this.advisorFactory = advisorFactory;
        this.filterParser = filterParser;
    }

    /**
     * @param question the user question (plain text body)
     * @param filter    optional metadata filter, e.g. source == 'owasp-top10-2021.pdf' AND page > 3
     * @param version   optional explicit document version; when set, that version is searched instead of only the latest
     * @param threshold optional similarity threshold (0.0 - 1.0) for this request only;
     *                  when missing, the configured value (SIMILARITY_THRESHOLD) is used
     */
    @PostMapping("/ask")
    public String ask(@RequestBody String question,
                      @RequestParam(value = "filter", required = false) String filter,
                      @RequestParam(value = "version", required = false) Integer version,
                      @RequestParam(value = "threshold", required = false) String threshold) {
        // Only a validated filter object reaches the vector store.
        // An invalid filter throws InvalidFilterException, answered with 400 by ApiExceptionHandler.
        Filter.Expression userFilter = filterParser.parse(filter).orElse(null);
        // Without an explicit version, only the latest version of each document is searched
        Filter.Expression filterExpression = resolveVersionFilter(userFilter, version);
        // An invalid threshold throws InvalidThresholdException, also answered with 400
        Double similarityThreshold = parseThreshold(threshold);

        return chatClient.prompt()
                .system(SYSTEM_PROMPT)
                .user(question)
                .advisors(advisorFactory.create(filterExpression, similarityThreshold))
                .call()
                .content();
    }

    /**
     * Reads the optional threshold parameter. Missing or blank means "use the configured value" (null).
     */
    static Double parseThreshold(String threshold) {
        if (threshold == null || threshold.isBlank()) {
            return null;
        }
        double value;
        try {
            value = Double.parseDouble(threshold.trim());
        } catch (NumberFormatException e) {
            throw new InvalidThresholdException("Threshold must be a number between 0 and 1, got: " + threshold);
        }
        if (Double.isNaN(value) || value < 0.0 || value > 1.0) {
            throw new InvalidThresholdException("Threshold must be between 0 and 1, got: " + threshold);
        }
        return value;
    }

    static Filter.Expression resolveVersionFilter(Filter.Expression userFilter, Integer version) {
        if (version != null) {
            Filter.Expression versionFilter = LatestVersionFilter.versionEquals(version);
            if (userFilter == null) {
                return versionFilter;
            }
            return new Filter.Expression(Filter.ExpressionType.AND, userFilter, versionFilter);
        }
        return LatestVersionFilter.applyDefaultLatest(userFilter);
    }
}
