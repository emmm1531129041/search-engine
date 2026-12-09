package com.searchengine.index;

import java.util.List;

/**
 * 仓库 README 倒排索引服务。
 */
public interface RepositoryIndexService {

    /**
     * 从 repository 表重建索引并写入索引文件。
     *
     * @return 建立索引的文档数量
     */
    int rebuildIndex();

    /**
     * 从二进制索引文件一次性加载索引到内存。
     */
    void loadIndex();

    /**
     * 获取当前倒排索引对应的 README 语料 SHA-256 指纹。
     *
     * @return 64 位小写十六进制语料指纹
     */
    String getCorpusFingerprint();

    /**
     * 使用搜索引擎模式分词，并按照匹配词频返回排序结果。
     *
     * @param query 查询语句
     * @return 按总词频降序排列的文档结果
     */
    List<RepositorySearchResult> search(String query);
}
