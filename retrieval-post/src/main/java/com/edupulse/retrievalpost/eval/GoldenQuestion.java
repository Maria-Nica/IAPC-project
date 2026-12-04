package com.edupulse.retrievalpost.eval;

import java.util.List;

/**
 * One entry of the golden set: a question and the documents that answer it.
 *
 * @param question        the question, phrased differently from the document titles
 * @param expectedSources file names (metadata "source") of the documents that contain the answer
 */
public record GoldenQuestion(String question, List<String> expectedSources) {
}
