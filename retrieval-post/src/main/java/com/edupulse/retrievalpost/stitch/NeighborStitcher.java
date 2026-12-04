package com.edupulse.retrievalpost.stitch;

import com.edupulse.retrievalpost.api.Chunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tokenizer.TokenCountEstimator;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Story 4, Task 2: neighbor stitching.
 * <p>
 * For every retrieved chunk (in ranking order) the chunks next to it in the same document version
 * (chunk_index - radius .. chunk_index + radius) are fetched and joined into one passage, so a sentence cut
 * at a chunk boundary reaches the model whole. Consecutive chunks overlap (ingest-static uses a token
 * overlap), so the repeated text is removed when they are joined.
 * <ul>
 *     <li>Neighbors are looked up by doc_id + version + chunk_index, so stitching never crosses documents or versions.</li>
 *     <li>A chunk already used in an earlier passage is not repeated.</li>
 *     <li>The total size of the passages stays within the token budget; when a stitched passage does not fit,
 *         the chunk alone is used, and when that does not fit either, it is left out.</li>
 *     <li>A chunk without doc_id / version / chunk_index, or a failed lookup, keeps the chunk as it is.</li>
 * </ul>
 */
public class NeighborStitcher {

    private static final Logger log = LoggerFactory.getLogger(NeighborStitcher.class);

    // Shorter matches between two chunks are treated as coincidence, not as the ingestion overlap
    private static final int MIN_OVERLAP_CHARS = 20;
    public static final String STITCHED_RANGE = "stitched_chunks";

    private final NeighborRepository repository;
    private final TokenCountEstimator tokens;
    private final int radius;
    private final int tokenBudget;

    public NeighborStitcher(NeighborRepository repository, TokenCountEstimator tokens, int radius, int tokenBudget) {
        this.repository = repository;
        this.tokens = tokens;
        this.radius = Math.max(0, radius);
        this.tokenBudget = tokenBudget;
    }

    public List<Chunk> stitch(String query, List<Chunk> hits) {
        List<Chunk> passages = new ArrayList<>();
        Set<String> used = new HashSet<>();
        int usedTokens = 0;

        // The neighbor lookups are independent, so they run in parallel; the passages are then built in ranking order
        Map<Integer, List<Chunk>> neighborsByHit = fetchNeighbors(query, hits);

        for (int i = 0; i < hits.size(); i++) {
            Chunk hit = hits.get(i);
            Position position = Position.of(hit);
            if (position != null && used.contains(position.key(position.index()))) {
                continue; // already part of an earlier passage
            }

            Chunk passage = position == null ? hit : stitchAround(hit, position, neighborsByHit.get(i), used);
            int passageTokens = tokens.estimate(passage.text());
            if (usedTokens + passageTokens > tokenBudget && passage != hit) {
                passage = hit; // the stitched passage does not fit: try the chunk alone
                passageTokens = tokens.estimate(hit.text());
            }
            if (usedTokens + passageTokens > tokenBudget) {
                log.info("Stitching: token budget of {} reached, {} of {} chunks used", tokenBudget, passages.size(), hits.size());
                break;
            }

            passages.add(passage);
            usedTokens += passageTokens;
            markUsed(passage, position, used);
        }
        log.info("Stitching: {} chunks in, {} passages out, {} tokens (budget {})", hits.size(), passages.size(), usedTokens, tokenBudget);
        return passages;
    }

    /**
     * Looks up the neighbors of every hit in parallel (one virtual thread per lookup).
     * A failed lookup is logged and has no entry, so that hit is used alone.
     */
    private Map<Integer, List<Chunk>> fetchNeighbors(String query, List<Chunk> hits) {
        Map<Integer, Future<List<Chunk>>> lookups = new LinkedHashMap<>();
        Map<Integer, List<Chunk>> neighbors = new LinkedHashMap<>();
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < hits.size(); i++) {
                Position position = Position.of(hits.get(i));
                if (position != null) {
                    lookups.put(i, executor.submit(() -> repository.findRange(position.docId(), position.version(),
                            Math.max(0, position.index() - radius), position.index() + radius, query)));
                }
            }
            for (Map.Entry<Integer, Future<List<Chunk>>> lookup : lookups.entrySet()) {
                try {
                    neighbors.put(lookup.getKey(), lookup.getValue().get());
                } catch (ExecutionException e) {
                    log.warn("Stitching: neighbor lookup failed for chunk {} ({}); using the chunk alone",
                            hits.get(lookup.getKey()).id(), e.getCause().getClass().getSimpleName());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }
        return neighbors;
    }

    private Chunk stitchAround(Chunk hit, Position position, List<Chunk> neighbors, Set<String> used) {
        if (neighbors == null) {
            return hit; // the lookup failed
        }

        // Keep only chunks of the same document version, ordered by chunk_index, without the ones already used
        TreeMap<Integer, Chunk> ordered = new TreeMap<>();
        ordered.put(position.index(), hit);
        for (Chunk neighbor : neighbors) {
            Position p = Position.of(neighbor);
            if (p != null && p.sameDocument(position) && !used.contains(p.key(p.index()))) {
                ordered.putIfAbsent(p.index(), neighbor);
            }
        }
        if (ordered.size() == 1) {
            return hit; // first/last chunk without neighbors on the other side, or a single-chunk document
        }

        StringBuilder text = new StringBuilder();
        for (Chunk chunk : ordered.values()) {
            text.replace(0, text.length(), join(text.toString(), chunk.text()));
        }

        Map<String, Object> metadata = new LinkedHashMap<>(hit.metadata());
        metadata.put(STITCHED_RANGE, ordered.firstKey() + "-" + ordered.lastKey());
        return new Chunk(hit.id(), text.toString(), metadata, hit.score());
    }

    private static void markUsed(Chunk passage, Position position, Set<String> used) {
        if (position == null) {
            return;
        }
        Object range = passage.metadata().get(STITCHED_RANGE);
        if (range == null) {
            used.add(position.key(position.index()));
            return;
        }
        String[] bounds = range.toString().split("-");
        for (int i = Integer.parseInt(bounds[0]); i <= Integer.parseInt(bounds[1]); i++) {
            used.add(position.key(i));
        }
    }

    /**
     * Joins two consecutive chunks, removing the text that ends the first one and starts the second one.
     */
    static String join(String first, String second) {
        if (first.isEmpty()) {
            return second;
        }
        int overlap = overlap(first, second);
        return overlap >= MIN_OVERLAP_CHARS
                ? first + second.substring(overlap)
                : first + "\n" + second;
    }

    /**
     * Length of the longest prefix of {@code second} that is also a suffix of {@code first},
     * computed in linear time with the KMP prefix function.
     */
    static int overlap(String first, String second) {
        int window = Math.min(first.length(), second.length());
        String combined = second.substring(0, window) + '\u0000' + first.substring(first.length() - window);
        int[] prefix = new int[combined.length()];
        for (int i = 1; i < combined.length(); i++) {
            int k = prefix[i - 1];
            while (k > 0 && combined.charAt(i) != combined.charAt(k)) {
                k = prefix[k - 1];
            }
            if (combined.charAt(i) == combined.charAt(k)) {
                k++;
            }
            prefix[i] = k;
        }
        return prefix[combined.length() - 1];
    }

    /**
     * Where a chunk sits: document, version and position inside that version.
     */
    record Position(String docId, Number version, int index) {

        static Position of(Chunk chunk) {
            Object docId = chunk.metadata().get("doc_id");
            Object version = chunk.metadata().get("version");
            Object index = chunk.metadata().get("chunk_index");
            if (docId == null || !(version instanceof Number v) || index == null) {
                return null;
            }
            try {
                int i = index instanceof Number n ? n.intValue() : Integer.parseInt(index.toString().trim());
                return new Position(docId.toString(), v, i);
            } catch (NumberFormatException e) {
                return null;
            }
        }

        boolean sameDocument(Position other) {
            return docId.equals(other.docId) && version.longValue() == other.version.longValue();
        }

        String key(int chunkIndex) {
            return docId + "|" + version.longValue() + "|" + chunkIndex;
        }
    }
}
