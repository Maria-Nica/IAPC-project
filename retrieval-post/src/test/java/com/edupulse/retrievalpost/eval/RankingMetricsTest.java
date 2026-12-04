package com.edupulse.retrievalpost.eval;

import com.edupulse.retrievalpost.api.Chunk;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class RankingMetricsTest {

    private static Chunk from(String source) {
        return new Chunk(source, "text", Map.of("source", source), 0.5);
    }

    private final List<Chunk> ranking = List.of(from("a.pdf"), from("b.pdf"), from("c.pdf"), from("d.pdf"));

    @Test
    void firstRelevantRankIsOneBased() {
        assertThat(RankingMetrics.firstRelevantRank(ranking, Set.of("c.pdf", "d.pdf"), 5)).isEqualTo(3);
        assertThat(RankingMetrics.reciprocalRank(3)).isEqualTo(1.0 / 3);
        assertThat(RankingMetrics.hit(3)).isEqualTo(1.0);
    }

    @Test
    void relevantChunkOutsideTopKCountsAsMissed() {
        int rank = RankingMetrics.firstRelevantRank(ranking, Set.of("d.pdf"), 2);

        assertThat(rank).isZero();
        assertThat(RankingMetrics.hit(rank)).isZero();
        assertThat(RankingMetrics.reciprocalRank(rank)).isZero();
    }

    @Test
    void reportAveragesTheQuestions() {
        RerankEvaluation.Report report = RerankEvaluation.Report.of(List.of(
                new RerankEvaluation.Row("q1", 1, 2, 1, true, 100),
                new RerankEvaluation.Row("q2", 4, 0, 2, true, 300)), 20, 5);

        assertThat(report.baselineRecall()).isEqualTo(0.5);
        assertThat(report.rerankedRecall()).isEqualTo(1.0);
        assertThat(report.baselineMrr()).isEqualTo(0.25);   // (1/2 + 0) / 2
        assertThat(report.rerankedMrr()).isEqualTo(0.75);   // (1 + 1/2) / 2
        assertThat(report.averageRerankMillis()).isEqualTo(200);
        assertThat(report.rerankFailures()).isZero();
    }
}
