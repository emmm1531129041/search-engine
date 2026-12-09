package com.searchengine.index;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 有界 Top-K 关键词结果收集器测试。
 */
class RepositoryIndexTopKTests {

    @Test
    void shouldRetainTheBestResultsAndPreserveDeterministicOrdering() {
        RepositorySearchResultTopK topK = new RepositorySearchResultTopK(2);
        topK.add(new RepositorySearchResult(3L, 2, 1));
        topK.add(new RepositorySearchResult(2L, 5, 1));
        topK.add(new RepositorySearchResult(1L, 5, 2));
        topK.add(new RepositorySearchResult(4L, 1, 1));

        assertEquals(List.of(1L, 2L), topK.results().stream()
                .map(RepositorySearchResult::documentId)
                .toList());
    }

    @Test
    void shouldUseDocumentIdAsTheFinalTieBreaker() {
        RepositorySearchResultTopK topK = new RepositorySearchResultTopK(3);
        topK.add(new RepositorySearchResult(9L, 4, 2));
        topK.add(new RepositorySearchResult(2L, 4, 2));
        topK.add(new RepositorySearchResult(5L, 4, 2));

        assertEquals(List.of(2L, 5L, 9L), topK.results().stream()
                .map(RepositorySearchResult::documentId)
                .toList());
    }

    @Test
    void shouldRejectNonPositiveResultLimit() {
        assertThrows(IllegalArgumentException.class, () -> new RepositorySearchResultTopK(0));
    }
}
