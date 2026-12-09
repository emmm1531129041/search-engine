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
     * 使用同一份不可变快照执行关键词检索并返回其语料指纹，避免并发重建时元数据错配。
     *
     * @param query 查询语句
     * @return 检索结果与对应的语料指纹
     */
    RepositoryIndexSearchResponse searchWithMetadata(String query, int limit);

    /**
     * 使用默认的完整结果集执行关键词检索。
     */
    default RepositoryIndexSearchResponse searchWithMetadata(String query) {
        return searchWithMetadata(query, Integer.MAX_VALUE);
    }

    /**
     * 使用搜索引擎模式分词，并按照匹配词频返回排序结果。
     *
     * @param query 查询语句
     * @return 按总词频降序排列的文档结果
     */
    List<RepositorySearchResult> search(String query);
}
