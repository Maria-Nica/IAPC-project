package com.edupulse.retrievalpost.pipeline;

import com.edupulse.retrievalpost.api.PostProcessRequest;
import com.edupulse.retrievalpost.api.PostProcessResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Story 4: everything that happens to the retrieved chunks before they reach the model.
 * Steps are added one by one (reranking, neighbor stitching); each step records its name in the response.
 */
@Service
public class PostRetrievalPipeline {

    private static final Logger log = LoggerFactory.getLogger(PostRetrievalPipeline.class);

    public PostProcessResponse process(PostProcessRequest request) {
        List<String> steps = new ArrayList<>();
        var documents = request.documents();

        log.info("Post-retrieval: received {} chunks, returned {} chunks, steps={}",
                request.documents().size(), documents.size(), steps);
        return new PostProcessResponse(documents, steps);
    }
}
