package com.searchengine.index;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Reciprocal Rank Fusion 排名与参数边界测试。
 */
class ReciprocalRankFusionTests {

    @Test
    void shouldFuseBothRankingsAndRetainCandidatesUniqueToEitherChannel() {
        List<FusedSearchResult> result = ReciprocalRankFusion.fuse(
                List.of(
                        new RepositorySearchResult(10L, 100, 2),
                        new RepositorySearchResult(20L, 80, 2),
                        new RepositorySearchResult(30L, 60, 1)),
                List.of(
                        new SemanticSearchResult(20L, 0.91),
                        new SemanticSearchResult(40L, 0.89),
                        new SemanticSearchResult(10L, 0.86)),
                2,
                60,
                1.0,
                1.0,
                10);

        assertEquals(List.of(20L, 10L, 40L), result.stream()
                .map(FusedSearchResult::documentId)
                .toList());
        assertEquals(1, result.get(0).keywordRank());
        assertEquals(1, result.get(0).semanticRank());
        assertEquals(1, result.get(1).keywordRank());
        assertEquals(0, result.get(1).semanticRank());
    }

    @Test
    void shouldUseTheFirstUniqueOccurrenceAsTheRank() {
        List<FusedSearchResult> result = ReciprocalRankFusion.fuse(
                List.of(
                        new RepositorySearchResult(1L, 10, 1),
                        new RepositorySearchResult(1L, 9, 1),
                        new RepositorySearchResult(2L, 8, 1)),
                List.of(
                        new SemanticSearchResult(2L, 0.9),
                        new SemanticSearchResult(2L, 0.8),
                        new SemanticSearchResult(3L, 0.7)),
                2,
                60,
                1.0,
                1.0,
                10);

        assertEquals(2, result.get(0).keywordRank());
        assertEquals(1, result.get(0).semanticRank());
        assertEquals(1, result.get(1).keywordRank());
        assertEquals(0, result.get(1).semanticRank());
        assertEquals(2, result.get(2).semanticRank());
    }

    @Test
    void shouldRespectChannelWeightsAndFinalResultLimit() {
        List<FusedSearchResult> result = ReciprocalRankFusion.fuse(
                List.of(new RepositorySearchResult(1L, 100, 1)),
                List.of(new SemanticSearchResult(2L, 0.99)),
                10,
                60,
                0.1,
                2.0,
                1);

        assertEquals(List.of(2L), result.stream().map(FusedSearchResult::documentId).toList());
    }

    @Test
    void shouldRejectInvalidFusionConfiguration() {
        assertThrows(IllegalArgumentException.class, () -> ReciprocalRankFusion.fuse(
                List.of(), List.of(), 0, 60, 1.0, 1.0, 10));
        assertThrows(IllegalArgumentException.class, () -> ReciprocalRankFusion.fuse(
                List.of(), List.of(), 10, 60, 0.0, 0.0, 10));
    }
}
