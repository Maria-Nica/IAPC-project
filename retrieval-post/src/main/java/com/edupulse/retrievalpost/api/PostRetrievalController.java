package com.edupulse.retrievalpost.api;

import com.edupulse.retrievalpost.pipeline.PostRetrievalPipeline;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Called by retrieval-pre (through Eureka) with the chunks found by the vector search.
 */
@RestController
@RequestMapping("/api")
public class PostRetrievalController {

    private final PostRetrievalPipeline pipeline;

    public PostRetrievalController(PostRetrievalPipeline pipeline) {
        this.pipeline = pipeline;
    }

    @PostMapping("/postprocess")
    public PostProcessResponse postProcess(@RequestBody PostProcessRequest request) {
        return pipeline.process(request);
    }
}
