package com.edupulse.retrievalpost.api;

import com.edupulse.retrievalpost.pipeline.PostRetrievalPipeline;
import com.edupulse.retrievalpost.rerank.CrossEncoderReranker;
import com.edupulse.retrievalpost.stitch.NeighborStitcher;
import org.springframework.ai.tokenizer.JTokkitTokenCountEstimator;

import java.util.List;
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
        // No neighbors are found, so the chunks come back as they are
        NeighborStitcher stitcher = new NeighborStitcher((docId, version, from, to, query) -> List.of(),
                new JTokkitTokenCountEstimator(), 1, 6000);
        // Reranker disabled: the chunks keep their order
        CrossEncoderReranker reranker = new CrossEncoderReranker((query, texts) -> List.of(), false, 20, 5, "test");
        mockMvc = MockMvcBuilders.standaloneSetup(
                new PostRetrievalController(new PostRetrievalPipeline(reranker, stitcher))).build();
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
