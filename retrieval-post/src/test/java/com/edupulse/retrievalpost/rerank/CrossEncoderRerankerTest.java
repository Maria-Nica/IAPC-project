package com.edupulse.retrievalpost.rerank;

import com.edupulse.retrievalpost.api.Chunk;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Story 4, Task 1: rerank the wider top-N down to top-K; keep the original order if the reranker fails.
 */
class CrossEncoderRerankerTest {

    private static final String MODEL = "BAAI/bge-reranker-base@test";

    // 20 retrieved chunks, in vector-search order c0..c19
    private final List<Chunk> retrieved = IntStream.range(0, 20)
            .mapToObj(i -> new Chunk("c" + i, "text " + i, Map.of("source", "s" + i + ".pdf"), 0.6 - i * 0.01))
            .toList();

    @Test
    void reranksTheTopNDownToTopKByCrossEncoderScore() {
        // the cross-encoder likes c7, then c3, then c19 most
        RerankerClient client = (query, texts) -> {
            List<RerankerClient.Score> scores = new ArrayList<>();
            for (int i = 0; i < texts.size(); i++) {
                double score = switch (i) {
                    case 7 -> 0.95;
                    case 3 -> 0.80;
                    case 19 -> 0.70;
                    default -> 0.01 * i;
                };
                scores.add(new RerankerClient.Score(i, score));
            }
            return scores;
        };

        CrossEncoderReranker.Result result = new CrossEncoderReranker(client, true, 20, 5, MODEL).rerank("q", retrieved);

        assertThat(result.reranked()).isTrue();
        assertThat(result.chunks()).hasSize(5);
        assertThat(result.chunks()).extracting(Chunk::id).startsWith("c7", "c3", "c19");
        assertThat(result.chunks().getFirst().metadata()).containsEntry(CrossEncoderReranker.RERANK_SCORE, 0.95);
        // the vector similarity score and the original metadata are kept for citations
        assertThat(result.chunks().getFirst().score()).isEqualTo(retrieved.get(7).score());
        assertThat(result.chunks().getFirst().metadata()).containsEntry("source", "s7.pdf");
    }

    @Test
    void onlyTheTopNChunksAreSentToTheReranker() {
        List<Integer> sent = new ArrayList<>();
        RerankerClient client = (query, texts) -> {
            sent.add(texts.size());
            return IntStream.range(0, texts.size()).mapToObj(i -> new RerankerClient.Score(i, 1.0 / (i + 1))).toList();
        };

        new CrossEncoderReranker(client, true, 10, 5, MODEL).rerank("q", retrieved);

        assertThat(sent).containsExactly(10);
    }

    @Test
    void keepsTheOriginalOrderWhenTheRerankerFails() {
        RerankerClient failing = (query, texts) -> {
            throw new IllegalStateException("reranker unavailable");
        };

        CrossEncoderReranker.Result result = new CrossEncoderReranker(failing, true, 20, 5, MODEL).rerank("q", retrieved);

        assertThat(result.reranked()).isFalse();
        assertThat(result.chunks()).extracting(Chunk::id).containsExactly("c0", "c1", "c2", "c3", "c4");
    }

    @Test
    void keepsTheOriginalOrderWhenTheRerankerAnswerIsUnusable() {
        // too few scores, and an index outside the list
        RerankerClient missingScores = (query, texts) -> List.of(new RerankerClient.Score(0, 0.9));
        RerankerClient badIndex = (query, texts) -> IntStream.range(0, texts.size())
                .mapToObj(i -> new RerankerClient.Score(i == 0 ? 99 : i, 0.5)).toList();

        assertThat(new CrossEncoderReranker(missingScores, true, 20, 5, MODEL).rerank("q", retrieved).reranked()).isFalse();
        assertThat(new CrossEncoderReranker(badIndex, true, 20, 5, MODEL).rerank("q", retrieved).chunks())
                .extracting(Chunk::id).containsExactly("c0", "c1", "c2", "c3", "c4");
    }

    @Test
    void disabledRerankerKeepsTheFirstTopKChunks() {
        RerankerClient neverCalled = (query, texts) -> {
            throw new AssertionError("must not be called");
        };

        CrossEncoderReranker.Result result = new CrossEncoderReranker(neverCalled, false, 20, 5, MODEL).rerank("q", retrieved);

        assertThat(result.reranked()).isFalse();
        assertThat(result.chunks()).hasSize(5);
    }

    @Test
    void fewerChunksThanTopKAreAllKept() {
        RerankerClient client = (query, texts) -> List.of(new RerankerClient.Score(0, 0.2), new RerankerClient.Score(1, 0.9));

        CrossEncoderReranker.Result result = new CrossEncoderReranker(client, true, 20, 5, MODEL)
                .rerank("q", retrieved.subList(0, 2));

        assertThat(result.chunks()).extracting(Chunk::id).containsExactly("c1", "c0");
    }
}
