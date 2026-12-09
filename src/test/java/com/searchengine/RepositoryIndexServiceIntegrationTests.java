package com.searchengine;

import com.searchengine.index.RepositoryIndexService;
import com.searchengine.index.RepositorySearchResult;
import com.searchengine.repository.entity.RepositoryEntity;
import com.searchengine.repository.mapper.RepositoryMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 仓库倒排索引的数据库与文件集成测试。
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = "search.index.file-path=target/test-index/repository-index.bin")
@Transactional
class RepositoryIndexServiceIntegrationTests {

    /** 仓库表数据访问接口。 */
    @Autowired
    private RepositoryMapper repositoryMapper;

    /** 仓库倒排索引服务。 */
    @Autowired
    private RepositoryIndexService repositoryIndexService;

    /**
     * 验证索引构建、BM25 排序和索引文件快速加载。
     */
    @Test
    void shouldBuildSearchAndReloadRepositoryIndex() {
        RepositoryEntity highFrequencyRepository = insertRepository(
                "test/high-frequency", "codexterm codexterm 结巴分词");
        RepositoryEntity lowFrequencyRepository = insertRepository(
                "test/low-frequency", "codexterm 搜索引擎");

        int indexedDocumentCount = repositoryIndexService.rebuildIndex();
        List<RepositorySearchResult> firstResults = repositoryIndexService.search("codexterm!!!");

        assertTrue(indexedDocumentCount >= 2, "建立索引的文档数量不应少于测试文档数量");
        assertEquals(highFrequencyRepository.getId(), firstResults.get(0).documentId(),
                "BM25 相关性更高的文档应排在首位");
        assertTrue(firstResults.get(0).score() > firstResults.get(1).score(), "BM25 分数更高的文档应排在前面");
        assertEquals(lowFrequencyRepository.getId(), firstResults.get(1).documentId(),
                "BM25 相关性较低的文档应排在后面");
        assertTrue(repositoryIndexService.search("的 和 是").isEmpty(),
                "只包含停用词的查询不应匹配任何文档");
        assertEquals(firstResults, repositoryIndexService.search("的 codexterm 和"),
                "查询中的停用词不应改变有效关键词的搜索结果");

        repositoryIndexService.loadIndex();
        assertEquals(firstResults, repositoryIndexService.search("codexterm!!!"),
                "从二进制文件重新加载后的搜索结果应保持一致");
    }

    /**
     * 插入一条用于构建索引的仓库测试数据。
     *
     * @param fullName 仓库完整名称
     * @param readme README 正文
     * @return 已回填主键的仓库实体
     */
    private RepositoryEntity insertRepository(String fullName, String readme) {
        RepositoryEntity repository = new RepositoryEntity();
        repository.setFullName(fullName);
        repository.setHtmlUrl("https://gitee.com/" + fullName);
        repository.setReadme(readme);
        repository.setRepositoryId(System.nanoTime());
        repositoryMapper.insert(repository);
        return repository;
    }
}
