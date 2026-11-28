package com.edupulse.apigateway;

import org.junit.jupiter.api.Test;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

import java.net.URI;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class QueryCharacterEncodingFilterTest {

    // How Postman sends "is_latest == true || source in ['a.pdf']": spaces and quotes encoded, the rest raw
    private static final String POSTMAN_QUERY = "filter=is_latest%20==%20true%20||%20source%20in%20[%27a.pdf%27]";

    @Test
    void partlyEncodedQueryBecomesFullyEncoded() {
        String normalized = QueryCharacterEncodingFilter.normalizeQuery(POSTMAN_QUERY);

        // A fully encoded query passes the gateway's strict check, so it is not encoded a second time
        URI uri = URI.create("http://retrieval-pre/api/compliance/ask?" + normalized);
        assertThat(UriComponentsBuilder.fromUri(uri).build(true)).isNotNull();
        assertThat(normalized).doesNotContain("|", "[", "]", "%2520");
    }

    @Test
    void decodedFilterValueStaysTheSame() {
        String normalized = QueryCharacterEncodingFilter.normalizeQuery(POSTMAN_QUERY);
        String value = normalized.substring("filter=".length());

        assertThat(UriUtils.decode(value, StandardCharsets.UTF_8))
                .isEqualTo("is_latest == true || source in ['a.pdf']");
    }

    @Test
    void severalParametersAndUndecodablePartsAreKept() {
        assertThat(QueryCharacterEncodingFilter.normalizeQuery("file=owasp/top10.pdf&x=100%"))
                .isEqualTo("file=owasp/top10.pdf&x=100%");
    }
}
