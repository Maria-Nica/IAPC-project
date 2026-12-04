package com.edupulse.retrievalpost.eval;

import com.edupulse.retrievalpost.api.Chunk;

import java.util.Collection;
import java.util.List;

/**
 * Ranking metrics used to compare the vector-search order with the reranked order.
 * A chunk is relevant when its "source" is one of the expected documents.
 */
public final class RankingMetrics {

    private RankingMetrics() {
    }

    /**
     * @return 1-based rank of the first relevant chunk within the first {@code k}, or 0 when there is none
     */
    public static int firstRelevantRank(List<Chunk> ranking, Collection<String> expectedSources, int k) {
        for (int i = 0; i < Math.min(k, ranking.size()); i++) {
            if (expectedSources.contains(String.valueOf(ranking.get(i).metadata().get("source")))) {
                return i + 1;
            }
        }
        return 0;
    }

    /** Recall@k for one question: 1 when a relevant chunk is in the first k, else 0. */
    public static double hit(int firstRelevantRank) {
        return firstRelevantRank > 0 ? 1.0 : 0.0;
    }

    /** Reciprocal rank for one question: 1 / rank of the first relevant chunk, or 0. */
    public static double reciprocalRank(int firstRelevantRank) {
        return firstRelevantRank > 0 ? 1.0 / firstRelevantRank : 0.0;
    }
}
