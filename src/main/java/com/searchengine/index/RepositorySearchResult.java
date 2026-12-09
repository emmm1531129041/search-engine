package com.searchengine.index;

/**
 * 仓库倒排索引搜索结果。
 *
 * @param documentId repository 表的主键，即文档 ID
 * @param score BM25 相关性分数
 * @param matchedTermCount 文档命中的查询词数量
 */
public record RepositorySearchResult(
        long documentId,
        double score,
        int matchedTermCount) {
}
