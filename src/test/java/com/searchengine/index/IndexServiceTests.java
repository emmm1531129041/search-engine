package com.searchengine.index;

import com.searchengine.repository.entity.RepositoryEntity;
import com.searchengine.repository.mapper.RepositoryMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 混合检索服务测试。
 */
class IndexServiceTests {

    @Test
    void shouldFuseUnionOfKeywordAndSemanticCandidatesWithRrf() {
        RepositoryIndexService repositoryIndexService = mock(RepositoryIndexService.class);
        RepositoryMapper repositoryMapper = mock(RepositoryMapper.class);
        SemanticSearchClient semanticSearchClient = mock(SemanticSearchClient.class);
        IndexService indexService = new IndexService(
                repositoryIndexService, repositoryMapper, semanticSearchClient,
                2, 60, 1.0, 1.0, 3);

        List<RepositorySearchResult> keywordResults = List.of(
                new RepositorySearchResult(10L, 100, 2),
                new RepositorySearchResult(20L, 80, 2),
                new RepositorySearchResult(30L, 60, 1));
        List<SemanticSearchResult> semanticResults = List.of(
                new SemanticSearchResult(20L, 0.91),
                new SemanticSearchResult(40L, 0.89),
                new SemanticSearchResult(10L, 0.86));
        List<RepositoryEntity> repositories = List.of(
                createRepository(20), createRepository(10), createRepository(40));

        when(repositoryIndexService.searchWithMetadata("Redis 缓存", 2))
                .thenReturn(new RepositoryIndexSearchResponse(keywordResults, "corpus-v1"));
        when(semanticSearchClient.search("Redis 缓存", 2))
                .thenReturn(new SemanticSearchResponse(semanticResults, "corpus-v1", "model-v1"));
        when(repositoryMapper.selectByIdsInOrder(List.of(20L, 10L, 40L))).thenReturn(repositories);

        List<RepositoryEntity> result = indexService.search("Redis 缓存");

        assertEquals(List.of(20L, 10L, 40L), result.stream().map(RepositoryEntity::getId).toList());
        verify(repositoryIndexService).searchWithMetadata("Redis 缓存", 2);
        verify(semanticSearchClient).search("Redis 缓存", 2);
        verify(repositoryMapper).selectByIdsInOrder(List.of(20L, 10L, 40L));
    }

    @Test
    void shouldReturnSemanticOnlyCandidatesWhenKeywordSearchHasNoHits() {
        RepositoryIndexService repositoryIndexService = mock(RepositoryIndexService.class);
        RepositoryMapper repositoryMapper = mock(RepositoryMapper.class);
        SemanticSearchClient semanticSearchClient = mock(SemanticSearchClient.class);
        IndexService indexService = new IndexService(
                repositoryIndexService, repositoryMapper, semanticSearchClient,
                2, 60, 1.0, 1.0, 3);

        List<RepositoryEntity> repositories = List.of(createRepository(8), createRepository(9));
        when(repositoryIndexService.searchWithMetadata("分布式缓存", 2))
                .thenReturn(new RepositoryIndexSearchResponse(List.of(), "corpus-v1"));
        when(semanticSearchClient.search("分布式缓存", 2)).thenReturn(new SemanticSearchResponse(
                List.of(new SemanticSearchResult(8L, 0.94), new SemanticSearchResult(9L, 0.89)),
                "corpus-v1",
                "model-v1"));
        when(repositoryMapper.selectByIdsInOrder(List.of(8L, 9L))).thenReturn(repositories);

        List<RepositoryEntity> result = indexService.search("分布式缓存");

        assertEquals(List.of(8L, 9L), result.stream().map(RepositoryEntity::getId).toList());
        verify(semanticSearchClient).search("分布式缓存", 2);
    }

    @Test
    void shouldFallbackToKeywordResultsWhenCorpusFingerprintsDiffer() {
        RepositoryIndexService repositoryIndexService = mock(RepositoryIndexService.class);
        RepositoryMapper repositoryMapper = mock(RepositoryMapper.class);
        SemanticSearchClient semanticSearchClient = mock(SemanticSearchClient.class);
        IndexService indexService = new IndexService(
                repositoryIndexService, repositoryMapper, semanticSearchClient,
                2, 60, 1.0, 1.0, 3);

        List<RepositorySearchResult> keywordResults = List.of(
                new RepositorySearchResult(7L, 3, 2),
                new RepositorySearchResult(8L, 2, 1));
        List<RepositoryEntity> repositories = List.of(createRepository(7), createRepository(8));

        when(repositoryIndexService.searchWithMetadata("Redis", 2))
                .thenReturn(new RepositoryIndexSearchResponse(keywordResults, "java-corpus-v1"));
        when(semanticSearchClient.search("Redis", 2)).thenReturn(new SemanticSearchResponse(
                List.of(new SemanticSearchResult(99L, 0.99)),
                "python-corpus-v2",
                "model-v1"));
        when(repositoryMapper.selectByIdsInOrder(List.of(7L, 8L))).thenReturn(repositories);

        List<RepositoryEntity> result = indexService.search("Redis");

        assertEquals(List.of(7L, 8L), result.stream().map(RepositoryEntity::getId).toList());
        verify(repositoryMapper).selectByIdsInOrder(List.of(7L, 8L));
    }

    @Test
    void shouldFallbackToKeywordResultsWhenSemanticServiceIsUnavailable() {
        RepositoryIndexService repositoryIndexService = mock(RepositoryIndexService.class);
        RepositoryMapper repositoryMapper = mock(RepositoryMapper.class);
        SemanticSearchClient semanticSearchClient = mock(SemanticSearchClient.class);
        IndexService indexService = new IndexService(
                repositoryIndexService, repositoryMapper, semanticSearchClient,
                2, 60, 1.0, 1.0, 3);

        List<RepositoryEntity> repositories = List.of(createRepository(11));
        when(repositoryIndexService.searchWithMetadata("Spring", 2)).thenReturn(
                new RepositoryIndexSearchResponse(List.of(
                        new RepositorySearchResult(11L, 4, 2)), "corpus-v1"));
        when(semanticSearchClient.search("Spring", 2))
                .thenThrow(new ResourceAccessException("Python service is offline"));
        when(repositoryMapper.selectByIdsInOrder(List.of(11L))).thenReturn(repositories);

        List<RepositoryEntity> result = indexService.search("Spring");

        assertEquals(1, result.size());
        assertEquals(11L, result.get(0).getId());
        verify(repositoryMapper).selectByIdsInOrder(List.of(11L));
    }

    @Test
    void shouldReturnEmptyWhenNeitherRetrievalChannelFindsCandidates() {
        RepositoryIndexService repositoryIndexService = mock(RepositoryIndexService.class);
        RepositoryMapper repositoryMapper = mock(RepositoryMapper.class);
        SemanticSearchClient semanticSearchClient = mock(SemanticSearchClient.class);
        IndexService indexService = new IndexService(
                repositoryIndexService, repositoryMapper, semanticSearchClient,
                2, 60, 1.0, 1.0, 3);

        when(repositoryIndexService.searchWithMetadata("unknown", 2))
                .thenReturn(new RepositoryIndexSearchResponse(List.of(), "corpus-v1"));
        when(semanticSearchClient.search("unknown", 2))
                .thenReturn(new SemanticSearchResponse(List.of(), "corpus-v1", "model-v1"));

        assertEquals(List.of(), indexService.search("unknown"));
        verify(semanticSearchClient).search("unknown", 2);
        verify(repositoryMapper, never()).selectByIdsInOrder(org.mockito.ArgumentMatchers.anyList());
    }

    @Test
    void shouldReturnEmptyForBlankQueryWithoutCallingRetrievers() {
        RepositoryIndexService repositoryIndexService = mock(RepositoryIndexService.class);
        RepositoryMapper repositoryMapper = mock(RepositoryMapper.class);
        SemanticSearchClient semanticSearchClient = mock(SemanticSearchClient.class);
        IndexService indexService = new IndexService(
                repositoryIndexService, repositoryMapper, semanticSearchClient);

        assertEquals(List.of(), indexService.search("  "));
        verify(repositoryIndexService, never()).searchWithMetadata(
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyInt());
        verify(semanticSearchClient, never()).search(
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyInt());
    }

    private static RepositoryEntity createRepository(long id) {
        RepositoryEntity repository = new RepositoryEntity();
        repository.setId(id);
        repository.setFullName("test/repository-" + id);
        repository.setHtmlUrl("https://gitee.com/test/repository-" + id);
        repository.setReadme("# Redis cache");
        repository.setRepositoryId(id + 10_000);
        return repository;
    }
}
