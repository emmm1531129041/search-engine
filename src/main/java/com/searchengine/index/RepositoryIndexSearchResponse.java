package com.searchengine.index;

import java.util.List;

/**
 * 来自同一份倒排索引快照的搜索结果及语料指纹。
 *
 * @param results 关键词检索结果
 * @param corpusFingerprint 该索引快照对应的 README 语料 SHA-256 指纹
 */
public record RepositoryIndexSearchResponse(
        List<RepositorySearchResult> results,
        String corpusFingerprint) {

    public RepositoryIndexSearchResponse {
        results = results == null ? List.of() : List.copyOf(results);
    }
}
