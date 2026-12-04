package com.edupulse.retrievalpost.eval;

import com.edupulse.retrievalpost.api.Chunk;
import com.edupulse.retrievalpost.rerank.CrossEncoderReranker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Story 4, Task 1: measures whether reranking improves the ranking on the golden set.
 * <p>
 * For each golden question the same top-N chunks as the real pipeline are retrieved from Qdrant. The first K
 * of the vector-search order (no reranking) are compared with the first K after the cross-encoder, using
 * recall@K and MRR@K, where a chunk is relevant if it comes from one of the expected documents.
 */
public class RerankEvaluation {

    private static final Logger log = LoggerFactory.getLogger(RerankEvaluation.class);

    private final VectorStore vectorStore;
    private final CrossEncoderReranker reranker;
    private final int topN;
    private final int topK;
    private final double similarityThreshold;

    public RerankEvaluation(VectorStore vectorStore, CrossEncoderReranker reranker,
                            int topN, int topK, double similarityThreshold) {
        this.vectorStore = vectorStore;
        this.reranker = reranker;
        this.topN = topN;
        this.topK = topK;
        this.similarityThreshold = similarityThreshold;
    }

    public static List<GoldenQuestion> loadGoldenSet(InputStream json) {
        try (json) {
            return JsonMapper.builder().build().readValue(json, new TypeReference<List<GoldenQuestion>>() {
            });
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the golden set", e);
        }
    }

    public Report evaluate(List<GoldenQuestion> goldenSet) {
        List<Row> rows = new ArrayList<>();
        for (GoldenQuestion golden : goldenSet) {
            List<Chunk> retrieved = vectorStore.similaritySearch(SearchRequest.builder()
                            .query(golden.question())
                            .topK(topN)
                            .similarityThreshold(similarityThreshold)
                            .build()).stream()
                    .map(d -> new Chunk(d.getId(), d.getText(), d.getMetadata(), d.getScore()))
                    .toList();

            CrossEncoderReranker.Result reranked = reranker.rerank(golden.question(), retrieved);

            rows.add(new Row(golden.question(),
                    RankingMetrics.firstRelevantRank(retrieved, golden.expectedSources(), topN),
                    RankingMetrics.firstRelevantRank(retrieved, golden.expectedSources(), topK),
                    RankingMetrics.firstRelevantRank(reranked.chunks(), golden.expectedSources(), topK),
                    reranked.reranked(), reranked.millis()));
        }
        Report report = Report.of(rows, topN, topK);
        log.info("Rerank evaluation on {} questions: recall@{} {} -> {}, MRR@{} {} -> {}, avg rerank {} ms",
                rows.size(), topK, report.baselineRecall(), report.rerankedRecall(),
                topK, report.baselineMrr(), report.rerankedMrr(), report.averageRerankMillis());
        return report;
    }

    /**
     * @param inCandidates   rank of the first relevant chunk among all top-N candidates (0 = none): the upper bound
     * @param baselineRank   rank of the first relevant chunk in the first K without reranking (0 = none)
     * @param rerankedRank   rank of the first relevant chunk in the first K after reranking (0 = none)
     * @param reranked       false when the reranker failed and the original order was kept
     * @param rerankMillis   time spent in the reranker
     */
    public record Row(String question, int inCandidates, int baselineRank, int rerankedRank,
                      boolean reranked, long rerankMillis) {
    }

    public record Report(int questions, int topN, int topK,
                         double candidatesRecall, double baselineRecall, double rerankedRecall,
                         double baselineMrr, double rerankedMrr,
                         long averageRerankMillis, int rerankFailures, List<Row> rows) {

        static Report of(List<Row> rows, int topN, int topK) {
            int n = Math.max(1, rows.size());
            return new Report(rows.size(), topN, topK,
                    round(rows.stream().mapToDouble(r -> RankingMetrics.hit(r.inCandidates())).sum() / n),
                    round(rows.stream().mapToDouble(r -> RankingMetrics.hit(r.baselineRank())).sum() / n),
                    round(rows.stream().mapToDouble(r -> RankingMetrics.hit(r.rerankedRank())).sum() / n),
                    round(rows.stream().mapToDouble(r -> RankingMetrics.reciprocalRank(r.baselineRank())).sum() / n),
                    round(rows.stream().mapToDouble(r -> RankingMetrics.reciprocalRank(r.rerankedRank())).sum() / n),
                    Math.round(rows.stream().filter(Row::reranked).mapToLong(Row::rerankMillis).average().orElse(0)),
                    (int) rows.stream().filter(r -> !r.reranked()).count(),
                    rows);
        }

        private static double round(double value) {
            return Math.round(value * 1000) / 1000.0;
        }
    }
}
