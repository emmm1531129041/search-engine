package com.searchengine.index;

import java.util.List;

/**
 * 双路召回诊断信息，仅供本地检索质量评测使用。
 *
 * @param keywordCandidateIds BM25 关键词候选，按排名顺序排列
 * @param semanticCandidateIds FAISS 语义候选，按相似度顺序排列
 * @param fusedCandidateIds RRF 融合后的候选
 * @param keywordCorpusFingerprint Java 倒排索引语料指纹
 * @param semanticCorpusFingerprint Python FAISS 语料指纹
 * @param semanticAvailable Python 语义服务是否可用
 * @param corpusConsistent 两路索引语料指纹是否一致
 * @param candidateDepth 每个召回通道的候选深度
 */
public record SearchDiagnostics(
        List<Long> keywordCandidateIds,
        List<Long> semanticCandidateIds,
        List<Long> fusedCandidateIds,
        String keywordCorpusFingerprint,
        String semanticCorpusFingerprint,
        boolean semanticAvailable,
        boolean corpusConsistent,
        int candidateDepth) {

    public SearchDiagnostics {
        keywordCandidateIds = keywordCandidateIds == null ? List.of() : List.copyOf(keywordCandidateIds);
        semanticCandidateIds = semanticCandidateIds == null ? List.of() : List.copyOf(semanticCandidateIds);
        fusedCandidateIds = fusedCandidateIds == null ? List.of() : List.copyOf(fusedCandidateIds);
    }
}
