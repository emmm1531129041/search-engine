package com.searchengine.index;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * BM25 公式与边界测试。
 */
class Bm25ScorerTests {

    @Test
    void shouldGiveRareTermsHigherInverseDocumentFrequency() {
        double rareTermIdf = Bm25Scorer.inverseDocumentFrequency(1_000, 10);
        double commonTermIdf = Bm25Scorer.inverseDocumentFrequency(1_000, 900);

        assertTrue(rareTermIdf > commonTermIdf);
        assertTrue(commonTermIdf > 0);
    }

    @Test
    void shouldNormalizeLongDocumentsWhenTermFrequencyIsEqual() {
        double idf = Bm25Scorer.inverseDocumentFrequency(100, 20);
        double shortDocumentScore = Bm25Scorer.score(3, 50, 200, idf, 1.2, 0.75);
        double longDocumentScore = Bm25Scorer.score(3, 500, 200, idf, 1.2, 0.75);

        assertTrue(shortDocumentScore > longDocumentScore);
    }

    @Test
    void shouldApplyDiminishingReturnsToRepeatedTermFrequency() {
        double idf = Bm25Scorer.inverseDocumentFrequency(100, 20);
        double once = Bm25Scorer.score(1, 100, 100, idf, 1.2, 0.75);
        double twice = Bm25Scorer.score(2, 100, 100, idf, 1.2, 0.75);
        double tenTimes = Bm25Scorer.score(10, 100, 100, idf, 1.2, 0.75);
        double twentyTimes = Bm25Scorer.score(20, 100, 100, idf, 1.2, 0.75);

        assertTrue(twice > once);
        assertTrue(tenTimes > twice);
        assertTrue(twentyTimes - tenTimes < twice - once);
    }

    @Test
    void shouldRejectInvalidCorpusAndScoringParameters() {
        assertThrows(IllegalArgumentException.class,
                () -> Bm25Scorer.inverseDocumentFrequency(10, 11));
        assertThrows(IllegalArgumentException.class,
                () -> Bm25Scorer.validateParameters(0, 0.75));
        assertThrows(IllegalArgumentException.class,
                () -> Bm25Scorer.validateParameters(1.2, 1.1));
    }
}
