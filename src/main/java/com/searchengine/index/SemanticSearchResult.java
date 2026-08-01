package com.searchengine.index;

/**
 * Python 语义搜索服务返回的单条结果。
 *
 * @param id repository 表的数据库主键
 * @param score 语义相似度分数
 */
public record SemanticSearchResult(Long id, double score) {
}
