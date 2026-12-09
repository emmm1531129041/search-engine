package com.searchengine.index;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reciprocal Rank Fusion：根据多个检索通道的名次融合候选结果。
 *
 * <p>RRF 不直接比较关键词词频和向量余弦分数，而是将它们各自转换为排名贡献，
 * 因此不要求不同检索模型的原始分数处于相同量纲。</p>
 */
public final class ReciprocalRankFusion {

    private static final Comparator<FusedSearchResult> RESULT_ORDER =
            Comparator.comparingDouble(FusedSearchResult::score).reversed()
                    .thenComparingInt(FusedSearchResult::bestRank)
                    .thenComparingLong(FusedSearchResult::documentId);

    private ReciprocalRankFusion() {
    }

    /**
     * 融合关键词和语义检索结果。每个通道先去重，再分别截取 candidateDepth 条。
     *
     * @param keywordResults 按关键词相关度降序排列的结果
     * @param semanticResults 按语义相似度降序排列的结果
     * @param candidateDepth 每个通道最多参与融合的候选数量
     * @param rrfK RRF 平滑常数，通常取 60
     * @param keywordWeight 关键词通道权重
     * @param semanticWeight 语义通道权重
     * @param resultLimit 最终返回数量
     * @return 按融合分数降序排列的去重结果
     */
    public static List<FusedSearchResult> fuse(
            List<RepositorySearchResult> keywordResults,
            List<SemanticSearchResult> semanticResults,
            int candidateDepth,
            int rrfK,
            double keywordWeight,
            double semanticWeight,
            int resultLimit) {
        validateArguments(candidateDepth, rrfK, keywordWeight, semanticWeight, resultLimit);

        Map<Long, MutableFusion> fused = new HashMap<>();
        addKeywordResults(fused, keywordResults, candidateDepth, rrfK, keywordWeight);
        addSemanticResults(fused, semanticResults, candidateDepth, rrfK, semanticWeight);

        return fused.entrySet().stream()
                .map(entry -> entry.getValue().toResult(entry.getKey()))
                .sorted(RESULT_ORDER)
                .limit(resultLimit)
                .toList();
    }

    private static void addKeywordResults(
            Map<Long, MutableFusion> fused,
            List<RepositorySearchResult> results,
            int candidateDepth,
            int rrfK,
            double weight) {
        Set<Long> seen = new HashSet<>();
        int rank = 0;
        for (RepositorySearchResult result : results) {
            if (rank >= candidateDepth) {
                break;
            }
            if (!seen.add(result.documentId())) {
                continue;
            }
            rank++;
            MutableFusion entry = fused.computeIfAbsent(result.documentId(), ignored -> new MutableFusion());
            entry.keywordRank = rank;
            entry.score += weight / (rrfK + (double) rank);
        }
    }

    private static void addSemanticResults(
            Map<Long, MutableFusion> fused,
            List<SemanticSearchResult> results,
            int candidateDepth,
            int rrfK,
            double weight) {
        Set<Long> seen = new HashSet<>();
        int rank = 0;
        for (SemanticSearchResult result : results) {
            if (rank >= candidateDepth) {
                break;
            }
            Long documentId = result.id();
            if (documentId == null || !seen.add(documentId)) {
                continue;
            }
            rank++;
            MutableFusion entry = fused.computeIfAbsent(documentId, ignored -> new MutableFusion());
            entry.semanticRank = rank;
            entry.score += weight / (rrfK + (double) rank);
        }
    }

    private static void validateArguments(
            int candidateDepth,
            int rrfK,
            double keywordWeight,
            double semanticWeight,
            int resultLimit) {
        if (candidateDepth < 1 || resultLimit < 1 || rrfK < 1) {
            throw new IllegalArgumentException("candidateDepth、resultLimit 和 rrfK 必须大于 0");
        }
        if (!Double.isFinite(keywordWeight) || keywordWeight < 0
                || !Double.isFinite(semanticWeight) || semanticWeight < 0
                || keywordWeight + semanticWeight <= 0) {
            throw new IllegalArgumentException("RRF 权重必须是有限非负数，且不能同时为 0");
        }
    }

    private static final class MutableFusion {
        private double score;
        private int keywordRank;
        private int semanticRank;

        private FusedSearchResult toResult(long documentId) {
            return new FusedSearchResult(documentId, score, keywordRank, semanticRank);
        }
    }
}
