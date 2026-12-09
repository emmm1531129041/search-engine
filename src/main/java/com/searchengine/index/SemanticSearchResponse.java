package com.searchengine.index;

import java.util.List;

/**
 * Python 语义搜索结果及其索引身份。
 *
 * @param results 按语义相似度排列的结果
 * @param corpusFingerprint 构建 FAISS 索引时使用的 README 语料指纹
 * @param modelFingerprint 构建 FAISS 索引时使用的 Embedding 模型指纹
 */
public record SemanticSearchResponse(
        List<SemanticSearchResult> results,
        String corpusFingerprint,
        String modelFingerprint) {

    public SemanticSearchResponse {
        results = results == null ? List.of() : List.copyOf(results);
    }
}
