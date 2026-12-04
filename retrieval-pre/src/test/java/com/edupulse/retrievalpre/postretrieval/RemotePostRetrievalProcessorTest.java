package com.edupulse.retrievalpre.postretrieval;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.Query;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class RemotePostRetrievalProcessorTest {

    private static final URI SERVICE = URI.create("http://retrieval-post:8080");
    private static final Query QUERY = new Query("how to prevent SQL injection");

    private final List<Document> retrieved = List.of(
            Document.builder().id("a").text("first chunk").metadata(Map.of("source", "a.pdf")).score(0.6).build(),
            Document.builder().id("b").text("second chunk").metadata(Map.of("source", "b.pdf")).score(0.5).build());

    private MockRestServiceServer server;
    private RestClient restClient;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        restClient = builder.build();
    }

    @Test
    void usesTheChunksReturnedByRetrievalPost() {
        server.expect(requestTo("http://retrieval-post:8080/api/postprocess"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.query").value("how to prevent SQL injection"))
                .andExpect(jsonPath("$.documents.length()").value(2))
                .andRespond(withSuccess("""
                        {"documents":[{"id":"b","text":"second chunk","metadata":{"source":"b.pdf"},"score":0.9}],
                         "steps":["rerank"]}""", MediaType.APPLICATION_JSON));

        List<Document> result = new RemotePostRetrievalProcessor(restClient, () -> SERVICE, true).process(QUERY, retrieved);

        assertThat(result).extracting(Document::getId).containsExactly("b");
        assertThat(result.getFirst().getMetadata()).containsEntry("source", "b.pdf");
        server.verify();
    }

    @Test
    void keepsTheOriginalOrderWhenRetrievalPostFails() {
        server.expect(requestTo("http://retrieval-post:8080/api/postprocess")).andRespond(withServerError());

        List<Document> result = new RemotePostRetrievalProcessor(restClient, () -> SERVICE, true).process(QUERY, retrieved);

        assertThat(result).isSameAs(retrieved);
    }

    @Test
    void keepsTheOriginalOrderWhenRetrievalPostIsNotRegistered() {
        RemotePostRetrievalProcessor processor = new RemotePostRetrievalProcessor(restClient, () -> {
            throw new IllegalStateException("No instance of retrieval-post in Eureka");
        }, true);

        assertThat(processor.process(QUERY, retrieved)).isSameAs(retrieved);
    }

    @Test
    void doesNotCallRetrievalPostWhenDisabledOrNothingWasFound() {
        RemotePostRetrievalProcessor disabled = new RemotePostRetrievalProcessor(restClient, () -> SERVICE, false);
        RemotePostRetrievalProcessor enabled = new RemotePostRetrievalProcessor(restClient, () -> SERVICE, true);

        assertThat(disabled.process(QUERY, retrieved)).isSameAs(retrieved);
        assertThat(enabled.process(QUERY, List.of())).isEmpty();
        server.verify(); // no request was made
    }
}
