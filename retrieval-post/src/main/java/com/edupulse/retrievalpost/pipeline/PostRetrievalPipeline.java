package com.edupulse.retrievalpost.pipeline;

import com.edupulse.retrievalpost.api.Chunk;
import com.edupulse.retrievalpost.api.PostProcessRequest;
import com.edupulse.retrievalpost.api.PostProcessResponse;
import com.edupulse.retrievalpost.rerank.CrossEncoderReranker;
import com.edupulse.retrievalpost.stitch.NeighborStitcher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Story 4: everything that happens to the retrieved chunks before they reach the model.
 * Each step records its name in the response.
 */
@Service
public class PostRetrievalPipeline {

    private static final Logger log = LoggerFactory.getLogger(PostRetrievalPipeline.class);

    private final CrossEncoderReranker reranker;
    private final NeighborStitcher stitcher;

    public PostRetrievalPipeline(CrossEncoderReranker reranker, NeighborStitcher stitcher) {
        this.reranker = reranker;
        this.stitcher = stitcher;
    }

    public PostProcessResponse process(PostProcessRequest request) {
        List<String> steps = new ArrayList<>();
        List<Chunk> documents = request.documents();

        if (!documents.isEmpty()) {
            // Task 1: top-N by vector similarity -> top-K by cross-encoder (original order if the reranker fails)
            CrossEncoderReranker.Result reranked = reranker.rerank(request.query(), documents);
            documents = reranked.chunks();
            steps.add(reranked.reranked() ? "rerank" : "rerank-skipped");

            // Task 2: add the neighbors of each kept chunk, within the token budget
            documents = stitcher.stitch(request.query(), documents);
            steps.add("stitch");
        }

        log.info("Post-retrieval: received {} chunks, returned {} chunks, steps={}",
                request.documents().size(), documents.size(), steps);
        return new PostProcessResponse(documents, steps);
    }
}
