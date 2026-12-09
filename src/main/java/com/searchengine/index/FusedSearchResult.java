package com.searchengine.index;

/**
 * Reciprocal Rank Fusion 的单条融合结果。
 *
 * @param documentId repository 表主键
 * @param score RRF 融合分数
 * @param keywordRank 关键词通道排名；0 表示未召回
 * @param semanticRank 语义通道排名；0 表示未召回
 */
public record FusedSearchResult(
        long documentId,
        double score,
        int keywordRank,
        int semanticRank) {

    /**
     * 获取该文档在所有召回通道中的最佳排名。
     */
    public int bestRank() {
        if (keywordRank == 0) {
            return semanticRank;
        }
        if (semanticRank == 0) {
            return keywordRank;
        }
        return Math.min(keywordRank, semanticRank);
    }
}
