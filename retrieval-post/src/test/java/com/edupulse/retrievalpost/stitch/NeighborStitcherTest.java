package com.edupulse.retrievalpost.stitch;

import com.edupulse.retrievalpost.api.Chunk;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tokenizer.JTokkitTokenCountEstimator;
import org.springframework.ai.tokenizer.TokenCountEstimator;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Story 4, Task 2: neighbor stitching by chunk_index, overlap removal, token budget, document boundaries.
 */
class NeighborStitcherTest {

    private static final TokenCountEstimator TOKENS = new JTokkitTokenCountEstimator();

    // Three consecutive chunks of document "doc-a" v1. Each repeats the end of the previous one,
    // like the token overlap used by ingest-static.
    private static final String C0 = "Employees must register every business trip in the portal before booking any travel.";
    private static final String C1 = "in the portal before booking any travel. All international travel requires director approval.";
    private static final String C2 = "All international travel requires director approval. Failure to obtain approval will be reported.";

    private final List<Chunk> store = new ArrayList<>(List.of(
            chunk("doc-a", 1, 0, C0), chunk("doc-a", 1, 1, C1), chunk("doc-a", 1, 2, C2),
            // same chunk_index values in another document and in another version: must never be stitched in
            chunk("doc-b", 1, 0, "Other document, first chunk."), chunk("doc-b", 1, 2, "Other document, third chunk."),
            chunk("doc-a", 2, 0, "Version two, first chunk."), chunk("doc-a", 2, 2, "Version two, third chunk."),
            // a document made of a single chunk
            chunk("doc-single", 1, 0, "The whole document fits in one chunk.")));

    // In-memory repository with the same filter semantics as the Qdrant one: doc_id + version + chunk_index range
    private final NeighborRepository repository = (docId, version, from, to, query) -> store.stream()
            .filter(c -> c.metadata().get("doc_id").equals(docId)
                    && ((Number) c.metadata().get("version")).longValue() == version.longValue()
                    && index(c) >= from && index(c) <= to)
            .toList();

    private final NeighborStitcher stitcher = new NeighborStitcher(repository, TOKENS, 1, 6000);

    @Test
    void middleChunkIsStitchedWithBothNeighborsWithoutRepeatingTheOverlap() {
        List<Chunk> result = stitcher.stitch("travel", List.of(store.get(1)));

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().text()).isEqualTo(
                "Employees must register every business trip in the portal before booking any travel."
                        + " All international travel requires director approval."
                        + " Failure to obtain approval will be reported.");
        assertThat(result.getFirst().metadata()).containsEntry(NeighborStitcher.STITCHED_RANGE, "0-2");
        // the hit keeps its own identity, score and metadata (used for citations)
        assertThat(result.getFirst().id()).isEqualTo("doc-a-1-1");
        assertThat(result.getFirst().metadata()).containsEntry("chunk_index", 1);
    }

    @Test
    void firstChunkOnlyGetsTheNextNeighbor() {
        Chunk result = stitcher.stitch("travel", List.of(store.get(0))).getFirst();

        assertThat(result.metadata()).containsEntry(NeighborStitcher.STITCHED_RANGE, "0-1");
        assertThat(result.text()).startsWith(C0).endsWith("requires director approval.");
    }

    @Test
    void lastChunkOnlyGetsThePreviousNeighbor() {
        Chunk result = stitcher.stitch("travel", List.of(store.get(2))).getFirst();

        assertThat(result.metadata()).containsEntry(NeighborStitcher.STITCHED_RANGE, "1-2");
        assertThat(result.text()).startsWith(C1).endsWith("will be reported.");
    }

    @Test
    void singleChunkDocumentIsReturnedUnchanged() {
        Chunk single = store.get(7);

        assertThat(stitcher.stitch("document", List.of(single))).containsExactly(single);
    }

    @Test
    void stitchingNeverCrossesDocumentOrVersionBoundaries() {
        Chunk result = stitcher.stitch("travel", List.of(store.get(1))).getFirst();

        assertThat(result.text()).doesNotContain("Other document", "Version two");
    }

    @Test
    void chunksAlreadyUsedAreNotRepeated() {
        // chunk 1 is retrieved first (passage 0-2); chunk 2 is retrieved too but is already inside that passage
        List<Chunk> result = stitcher.stitch("travel", List.of(store.get(1), store.get(2)));

        assertThat(result).hasSize(1);
    }

    @Test
    void tokenBudgetIsEnforced() {
        int oneChunk = TOKENS.estimate(C1);
        NeighborStitcher tight = new NeighborStitcher(repository, TOKENS, 1, oneChunk);

        List<Chunk> result = tight.stitch("travel", List.of(store.get(1), store.get(7)));

        // the stitched passage does not fit, so the chunk alone is used; the next chunk no longer fits
        assertThat(result).hasSize(1);
        assertThat(result.getFirst().text()).isEqualTo(C1);
        assertThat(result.stream().mapToInt(c -> TOKENS.estimate(c.text())).sum()).isLessThanOrEqualTo(oneChunk);
    }

    @Test
    void chunkWithoutPositionMetadataIsKeptAsItIs() {
        Chunk noMetadata = new Chunk("x", "Text without metadata.", Map.of(), 0.4);

        assertThat(stitcher.stitch("q", List.of(noMetadata))).containsExactly(noMetadata);
    }

    @Test
    void failedLookupKeepsTheChunkAlone() {
        NeighborStitcher failing = new NeighborStitcher((docId, version, from, to, query) -> {
            throw new IllegalStateException("Qdrant unavailable");
        }, TOKENS, 1, 6000);

        assertThat(failing.stitch("travel", List.of(store.get(1)))).containsExactly(store.get(1));
    }

    @Test
    void neighborLookupsRunInParallel() {
        // each lookup takes 300 ms: one after another, 5 lookups would take 1.5 s
        NeighborStitcher slow = new NeighborStitcher((docId, version, from, to, query) -> {
            try {
                Thread.sleep(300);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return List.of();
        }, TOKENS, 1, 6000);
        List<Chunk> hits = List.of(chunk("d1", 1, 3, "one"), chunk("d2", 1, 3, "two"), chunk("d3", 1, 3, "three"),
                chunk("d4", 1, 3, "four"), chunk("d5", 1, 3, "five"));

        long start = System.nanoTime();
        List<Chunk> result = slow.stitch("q", hits);
        long millis = (System.nanoTime() - start) / 1_000_000;

        assertThat(result).hasSize(5);
        assertThat(millis).isLessThan(1000);
    }

    @Test
    void overlapIsDetectedOnlyWhenItIsLongEnough() {
        assertThat(NeighborStitcher.join("alpha beta gamma delta", "gamma delta epsilon"))
                .isEqualTo("alpha beta gamma delta\ngamma delta epsilon"); // 11 chars: treated as coincidence
        assertThat(NeighborStitcher.join(C0, C1))
                .isEqualTo(C0 + " All international travel requires director approval.");
    }

    private static Chunk chunk(String docId, int version, int index, String text) {
        return new Chunk(docId + "-" + version + "-" + index, text,
                Map.of("doc_id", docId, "version", version, "chunk_index", index, "source", docId + ".pdf", "page", 1),
                0.5);
    }

    private static int index(Chunk chunk) {
        return ((Number) chunk.metadata().get("chunk_index")).intValue();
    }
}
