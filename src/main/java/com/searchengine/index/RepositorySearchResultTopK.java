package com.searchengine.index;

import java.util.Comparator;
import java.util.PriorityQueue;
import java.util.List;

/**
 * 有界关键词结果收集器，始终只保留当前排名最高的 Top-N 条记录。
 */
final class RepositorySearchResultTopK {

    private static final Comparator<RepositorySearchResult> BEST_FIRST = Comparator
            .comparingInt(RepositorySearchResult::frequency).reversed()
            .thenComparing(Comparator.comparingInt(RepositorySearchResult::matchedTermCount).reversed())
            .thenComparingLong(RepositorySearchResult::documentId);

    private final int limit;
    private final PriorityQueue<RepositorySearchResult> worstFirst;

    RepositorySearchResultTopK(int limit) {
        if (limit < 1) {
            throw new IllegalArgumentException("Top-K 数量必须大于 0");
        }
        this.limit = limit;
        this.worstFirst = new PriorityQueue<>(Math.min(limit, 1_024), BEST_FIRST.reversed());
    }

    void add(RepositorySearchResult candidate) {
        if (worstFirst.size() < limit) {
            worstFirst.offer(candidate);
        } else if (BEST_FIRST.compare(candidate, worstFirst.peek()) < 0) {
            worstFirst.poll();
            worstFirst.offer(candidate);
        }
    }

    List<RepositorySearchResult> results() {
        return worstFirst.stream().sorted(BEST_FIRST).toList();
    }
}
