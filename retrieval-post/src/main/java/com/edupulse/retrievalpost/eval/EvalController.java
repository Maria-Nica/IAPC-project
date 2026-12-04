package com.edupulse.retrievalpost.eval;

import com.edupulse.retrievalpost.rerank.CrossEncoderReranker;
import com.edupulse.retrievalpost.rerank.RerankProperties;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;

/**
 * Runs the reranker evaluation on the golden set with one request:
 * {@code POST http://localhost:8080/retrieval-post/api/eval/reranker}.
 * It calls the embedding API once per question and the reranker once per question.
 */
@RestController
@RequestMapping("/api/eval")
public class EvalController {

    private final RerankEvaluation evaluation;
    private final Resource goldenSet;

    public EvalController(VectorStore vectorStore, CrossEncoderReranker reranker, RerankProperties rerank,
                          @Value("${app.grounding.similarity-threshold}") double similarityThreshold,
                          @Value("${app.evaluation.golden-set-path}") Resource goldenSet) {
        this.evaluation = new RerankEvaluation(vectorStore, reranker, rerank.topN(), rerank.topK(), similarityThreshold);
        this.goldenSet = goldenSet;
    }

    @PostMapping("/reranker")
    public RerankEvaluation.Report evaluateReranker() throws IOException {
        return evaluation.evaluate(RerankEvaluation.loadGoldenSet(goldenSet.getInputStream()));
    }
}
