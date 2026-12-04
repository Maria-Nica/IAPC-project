package com.edupulse.retrievalpost.eval;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Keeps the golden set consistent with the corpus: every expected document must exist in resources/owasp.
 */
class GoldenSetTest {

    @Test
    void goldenSetLoadsAndPointsOnlyToDocumentsOfTheCorpus() throws IOException {
        List<GoldenQuestion> goldenSet = RerankEvaluation.loadGoldenSet(
                getClass().getResourceAsStream("/eval/golden-set.json"));

        Set<String> corpus;
        try (Stream<Path> files = Files.walk(Path.of("../resources/owasp"))) {
            corpus = files.map(p -> p.getFileName().toString()).collect(Collectors.toSet());
        }

        assertThat(goldenSet).hasSizeGreaterThanOrEqualTo(20);
        assertThat(goldenSet).allSatisfy(q -> {
            assertThat(q.question()).isNotBlank();
            assertThat(q.expectedSources()).isNotEmpty();
            assertThat(corpus).containsAll(q.expectedSources());
        });
    }
}
