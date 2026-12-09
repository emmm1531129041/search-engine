package com.searchengine.index;

/**
 * Okapi BM25 词项相关性评分。
 */
public final class Bm25Scorer {

    private Bm25Scorer() {
    }

    /**
     * 计算带正值平滑的 IDF。
     *
     * @param documentCount 语料文档总数
     * @param documentFrequency 包含当前词项的文档数
     * @return 逆文档频率
     */
    public static double inverseDocumentFrequency(int documentCount, int documentFrequency) {
        if (documentCount < 1 || documentFrequency < 1 || documentFrequency > documentCount) {
            throw new IllegalArgumentException("文档总数和词项文档频率不合法");
        }
        return Math.log1p(
                (documentCount - documentFrequency + 0.5) / (documentFrequency + 0.5));
    }

    /**
     * 计算单个词项对一个文档的 BM25 分数贡献。
     *
     * @param termFrequency 词项在当前文档中的出现次数
     * @param documentLength 当前文档的有效词项数量
     * @param averageDocumentLength 语料平均文档长度
     * @param inverseDocumentFrequency 词项 IDF
     * @param k1 词频饱和参数
     * @param b 文档长度归一化参数
     * @return BM25 分数贡献
     */
    public static double score(
            int termFrequency,
            int documentLength,
            double averageDocumentLength,
            double inverseDocumentFrequency,
            double k1,
            double b) {
        validateParameters(k1, b);
        if (termFrequency < 1 || documentLength < 0
                || !Double.isFinite(averageDocumentLength) || averageDocumentLength <= 0
                || !Double.isFinite(inverseDocumentFrequency) || inverseDocumentFrequency < 0) {
            throw new IllegalArgumentException("BM25 文档统计参数不合法");
        }

        double lengthNormalization = 1.0 - b + b * documentLength / averageDocumentLength;
        double termFrequencyNormalization =
                termFrequency * (k1 + 1.0) / (termFrequency + k1 * lengthNormalization);
        return inverseDocumentFrequency * termFrequencyNormalization;
    }

    /**
     * 校验 BM25 全局参数。
     */
    public static void validateParameters(double k1, double b) {
        if (!Double.isFinite(k1) || k1 <= 0
                || !Double.isFinite(b) || b < 0 || b > 1) {
            throw new IllegalArgumentException("BM25 参数要求 k1 > 0 且 0 <= b <= 1");
        }
    }
}
