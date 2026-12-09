package com.searchengine.index;

import com.searchengine.repository.entity.RepositoryEntity;
import com.searchengine.repository.mapper.RepositoryMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;

import java.util.List;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * HTTP 接口索引服务测试。
 */
class IndexServiceTests {

    /**
     * 语料指纹一致时，按语义顺序返回两路索引的交集。
     */
    @Test
    void shouldIntersectIndexAndSemanticIdsInSemanticOrderWhenFingerprintsMatch() {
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

        when(repositoryIndexService.searchWithMetadata("数据结构"))
                .thenReturn(new RepositoryIndexSearchResponse(indexResults, "corpus-v1"));
        when(semanticSearchClient.search("数据结构"))
                .thenReturn(new SemanticSearchResponse(semanticResults, "corpus-v1", "model-v1"));
        when(repositoryMapper.selectByIdsInOrder(List.of(3L, 2L))).thenReturn(repositories);

        List<RepositoryEntity> result = indexService.search("数据结构");

        assertEquals(2, result.size());
        assertEquals(3L, result.get(0).getId());
        assertEquals(2L, result.get(1).getId());
        verify(repositoryIndexService).searchWithMetadata("数据结构");
        verify(semanticSearchClient).search("数据结构");
        verify(repositoryMapper).selectByIdsInOrder(List.of(3L, 2L));
    }

    /**
     * 两路索引语料不同步时，不能使用不可信的语义 ID 交集。
     */
    @Test
    void shouldFallbackToKeywordResultsWhenCorpusFingerprintsDiffer() {
        RepositoryIndexService repositoryIndexService = mock(RepositoryIndexService.class);
        RepositoryMapper repositoryMapper = mock(RepositoryMapper.class);
        SemanticSearchClient semanticSearchClient = mock(SemanticSearchClient.class);
        IndexService indexService = new IndexService(
                repositoryIndexService, repositoryMapper, semanticSearchClient);

        List<RepositorySearchResult> indexResults = List.of(
                new RepositorySearchResult(7L, 3, 2),
                new RepositorySearchResult(8L, 2, 1));
        List<RepositoryEntity> repositories = List.of(createRepository(7), createRepository(8));

        when(repositoryIndexService.searchWithMetadata("Redis"))
                .thenReturn(new RepositoryIndexSearchResponse(indexResults, "java-corpus-v1"));
        when(semanticSearchClient.search("Redis")).thenReturn(new SemanticSearchResponse(
                List.of(new SemanticSearchResult(99L, 0.99)),
                "python-corpus-v2",
                "model-v1"));
        when(repositoryMapper.selectByIdsInOrder(List.of(7L, 8L))).thenReturn(repositories);

        List<RepositoryEntity> result = indexService.search("Redis");

        assertEquals(List.of(7L, 8L), result.stream().map(RepositoryEntity::getId).toList());
        verify(repositoryMapper).selectByIdsInOrder(List.of(7L, 8L));
    }

    /**
     * Python 服务不可用时，关键词检索仍然可以独立提供结果。
     */
    @Test
    void shouldFallbackToKeywordResultsWhenSemanticServiceIsUnavailable() {
        RepositoryIndexService repositoryIndexService = mock(RepositoryIndexService.class);
        RepositoryMapper repositoryMapper = mock(RepositoryMapper.class);
        SemanticSearchClient semanticSearchClient = mock(SemanticSearchClient.class);
        IndexService indexService = new IndexService(
                repositoryIndexService, repositoryMapper, semanticSearchClient);

        List<RepositoryEntity> repositories = List.of(createRepository(11));
        when(repositoryIndexService.searchWithMetadata("Spring")).thenReturn(
                new RepositoryIndexSearchResponse(List.of(new RepositorySearchResult(11L, 4, 2)), "corpus-v1"));
        when(semanticSearchClient.search("Spring"))
                .thenThrow(new ResourceAccessException("Python service is offline"));
        when(repositoryMapper.selectByIdsInOrder(List.of(11L))).thenReturn(repositories);

        List<RepositoryEntity> result = indexService.search("Spring");

        assertEquals(1, result.size());
        assertEquals(11L, result.get(0).getId());
        verify(repositoryMapper).selectByIdsInOrder(List.of(11L));
    }

    /**
     * 没有关键词候选时，不必调用 Python 语义服务。
     */
    @Test
    void shouldSkipSemanticSearchWhenKeywordIndexHasNoCandidates() {
        RepositoryIndexService repositoryIndexService = mock(RepositoryIndexService.class);
        RepositoryMapper repositoryMapper = mock(RepositoryMapper.class);
        SemanticSearchClient semanticSearchClient = mock(SemanticSearchClient.class);
        IndexService indexService = new IndexService(
                repositoryIndexService, repositoryMapper, semanticSearchClient);

        when(repositoryIndexService.searchWithMetadata("unknown"))
                .thenReturn(new RepositoryIndexSearchResponse(List.of(), "corpus-v1"));

        assertEquals(List.of(), indexService.search("unknown"));
        verify(semanticSearchClient, never()).search("unknown");
        verify(repositoryMapper, never()).selectByIdsInOrder(org.mockito.ArgumentMatchers.anyList());
    }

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
