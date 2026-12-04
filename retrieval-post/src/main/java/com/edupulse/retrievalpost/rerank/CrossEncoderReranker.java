package com.edupulse.retrievalpost.rerank;

import com.edupulse.retrievalpost.api.Chunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Story 4, Task 1: reranks the wider top-N of the vector search with a cross-encoder and keeps the top-K.
 * <p>
 * The vector search compares embeddings computed separately for the question and each chunk. A cross-encoder
 * reads the question and the chunk together, which is slower but more precise, so it is applied only to the
 * few chunks the vector search returned.
 * <p>
 * If the reranker is disabled, unreachable, slow or returns an unusable answer, the original order is kept
 * (the first top-K chunks of the vector search).
 */
public class CrossEncoderReranker {

    private static final Logger log = LoggerFactory.getLogger(CrossEncoderReranker.class);
    public static final String RERANK_SCORE = "rerank_score";

    private final RerankerClient client;
    private final boolean enabled;
    private final int topN;
    private final int topK;
    private final String model;

    public CrossEncoderReranker(RerankerClient client, boolean enabled, int topN, int topK, String model) {
        this.client = client;
        this.enabled = enabled;
        this.topN = topN;
        this.topK = topK;
        this.model = model;
    }

    public Result rerank(String query, List<Chunk> retrieved) {
        List<Chunk> candidates = retrieved.subList(0, Math.min(topN, retrieved.size()));
        if (!enabled || candidates.size() <= 1) {
            return Result.originalOrder(candidates, topK);
        }

        long start = System.nanoTime();
        try {
            List<RerankerClient.Score> scores = client.rerank(query, candidates.stream().map(Chunk::text).toList());
            validate(scores, candidates.size());

            List<Chunk> reranked = scores.stream()
                    .sorted(Comparator.comparingDouble(RerankerClient.Score::score).reversed())
                    .limit(topK)
                    .map(s -> withRerankScore(candidates.get(s.index()), s.score()))
                    .toList();

            long millis = (System.nanoTime() - start) / 1_000_000;
            log.info("Rerank: {} -> {} chunks with {} in {} ms", candidates.size(), reranked.size(), model, millis);
            return new Result(reranked, true, millis);
        } catch (RuntimeException e) {
            log.warn("Rerank failed ({}: {}); keeping the original order", e.getClass().getSimpleName(), e.getMessage());
            return Result.originalOrder(candidates, topK);
        }
    }

    private static void validate(List<RerankerClient.Score> scores, int candidates) {
        if (scores.size() != candidates) {
            throw new IllegalStateException("expected " + candidates + " scores, got " + scores.size());
        }
        boolean[] seen = new boolean[candidates];
        for (RerankerClient.Score score : scores) {
            if (score.index() < 0 || score.index() >= candidates || seen[score.index()]) {
                throw new IllegalStateException("invalid score index " + score.index());
            }
            seen[score.index()] = true;
        }
    }

    private static Chunk withRerankScore(Chunk chunk, double score) {
        Map<String, Object> metadata = new LinkedHashMap<>(chunk.metadata());
        metadata.put(RERANK_SCORE, score);
        return new Chunk(chunk.id(), chunk.text(), metadata, chunk.score());
    }

    /**
     * @param chunks   the chunks to use, best first
     * @param reranked false when the original order was kept
     * @param millis   time spent in the reranker (0 when it was not used)
     */
    public record Result(List<Chunk> chunks, boolean reranked, long millis) {

        static Result originalOrder(List<Chunk> candidates, int topK) {
            return new Result(candidates.subList(0, Math.min(topK, candidates.size())), false, 0);
        }
    }
}
