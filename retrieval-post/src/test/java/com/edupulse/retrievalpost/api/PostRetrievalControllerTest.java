package com.edupulse.retrievalpost.api;

import com.edupulse.retrievalpost.pipeline.PostRetrievalPipeline;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PostRetrievalControllerTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new PostRetrievalController(new PostRetrievalPipeline())).build();
    }

    @Test
    void returnsTheChunksWithTheirMetadata() throws Exception {
        mockMvc.perform(post("/api/postprocess")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"query":"how to prevent SQL injection",
                                 "documents":[{"id":"a","text":"first","metadata":{"source":"a.pdf","page":3},"score":0.6}]}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documents[0].id").value("a"))
                .andExpect(jsonPath("$.documents[0].metadata.source").value("a.pdf"))
                .andExpect(jsonPath("$.documents[0].score").value(0.6));
    }

    @Test
    void emptyListOfChunksIsAccepted() throws Exception {
        mockMvc.perform(post("/api/postprocess")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"anything\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documents.length()").value(0));
    }
}
