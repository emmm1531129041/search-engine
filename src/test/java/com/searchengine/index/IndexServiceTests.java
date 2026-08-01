package com.searchengine.index;

import com.searchengine.repository.entity.RepositoryEntity;
import com.searchengine.repository.mapper.RepositoryMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * HTTP 接口索引服务测试。
 */
class IndexServiceTests {

    /**
     * 验证只使用前 1000 个倒排索引 ID，并按照语义结果顺序取交集。
     */
    @Test
    void shouldIntersectIndexAndSemanticIdsInSemanticOrder() {
        RepositoryIndexService repositoryIndexService = mock(RepositoryIndexService.class);
        RepositoryMapper repositoryMapper = mock(RepositoryMapper.class);
        SemanticSearchClient semanticSearchClient = mock(SemanticSearchClient.class);
        IndexService indexService = new IndexService(
                repositoryIndexService, repositoryMapper, semanticSearchClient);

        List<RepositorySearchResult> indexResults = LongStream.rangeClosed(1, 1_005)
                .mapToObj(id -> new RepositorySearchResult(id, 1, 1))
                .toList();
        List<SemanticSearchResult> semanticResults = List.of(
                new SemanticSearchResult(1_002L, 0.99),
                new SemanticSearchResult(3L, 0.88),
                new SemanticSearchResult(1_001L, 0.77),
                new SemanticSearchResult(2L, 0.66),
                new SemanticSearchResult(3L, 0.55));
        List<RepositoryEntity> repositories = List.of(createRepository(3), createRepository(2));

        when(repositoryIndexService.search("数据结构")).thenReturn(indexResults);
        when(semanticSearchClient.search("数据结构")).thenReturn(semanticResults);
        when(repositoryMapper.selectByIdsInOrder(List.of(3L, 2L))).thenReturn(repositories);

        List<RepositoryEntity> result = indexService.search("数据结构");

        assertEquals(2, result.size());
        assertEquals(3L, result.get(0).getId());
        assertEquals(2L, result.get(1).getId());
        verify(repositoryIndexService).search("数据结构");
        verify(semanticSearchClient).search("数据结构");
        verify(repositoryMapper).selectByIdsInOrder(List.of(3L, 2L));
    }

    /**
     * 创建测试仓库实体。
     *
     * @param id 数据库主键
     * @return 仓库实体
     */
    private static RepositoryEntity createRepository(long id) {
        RepositoryEntity repository = new RepositoryEntity();
        repository.setId(id);
        repository.setFullName("test/repository-" + id);
        repository.setHtmlUrl("https://gitee.com/test/repository-" + id);
        repository.setReadme("# 数据结构");
        repository.setRepositoryId(id + 10_000);
        return repository;
    }
}
