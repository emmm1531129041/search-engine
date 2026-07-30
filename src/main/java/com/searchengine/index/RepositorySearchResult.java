package com.searchengine.index;

/**
 * 仓库倒排索引搜索结果。
 *
 * @param documentId repository 表的主键，即文档 ID
 * @param frequency 查询词在文档中出现的总频次
 * @param matchedTermCount 文档命中的查询词数量
 */
public record RepositorySearchResult(
        long documentId,
        int frequency,
        int matchedTermCount) {
}
