package com.edupulse.retrievalpost.stitch;

import com.edupulse.retrievalpost.api.Chunk;

import java.util.List;

/**
 * Finds the chunks of one version of one document whose chunk_index is in a range.
 */
public interface NeighborRepository {

    /**
     * @param docId     the document (never mixes documents)
     * @param version   the document version (never mixes versions)
     * @param fromIndex first chunk_index, inclusive
     * @param toIndex   last chunk_index, inclusive
     * @param query     the user question (the vector store needs one for a search)
     */
    List<Chunk> findRange(String docId, Number version, int fromIndex, int toIndex, String query);
}
