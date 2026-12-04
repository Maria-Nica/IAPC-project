package com.edupulse.retrievalpost.rerank;

import java.util.List;

/**
 * Scores how relevant each text is to the query (a cross-encoder reads the query and the text together).
 */
public interface RerankerClient {

    /**
     * @return one score per text, identified by its position in {@code texts}
     */
    List<Score> rerank(String query, List<String> texts);

    record Score(int index, double score) {
    }
}
