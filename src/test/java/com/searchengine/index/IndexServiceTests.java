package com.searchengine.index;

import com.searchengine.repository.entity.RepositoryEntity;
import com.searchengine.repository.mapper.RepositoryMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * HTTP 接口索引服务测试。
 */
class IndexServiceTests {

    /**
     * 验证搜索结果不会超过 1000 条，并保持底层索引的排序。
     */
    @Test
    void shouldReturnAtMostOneThousandRepositoriesInIndexOrder() {
        RepositoryIndexService repositoryIndexService = mock(RepositoryIndexService.class);
        RepositoryMapper repositoryMapper = mock(RepositoryMapper.class);
        IndexService indexService = new IndexService(repositoryIndexService, repositoryMapper);

        List<RepositorySearchResult> indexResults = LongStream.rangeClosed(1, 1_005)
                .mapToObj(id -> new RepositorySearchResult(id, 1, 1))
                .toList();
        List<RepositoryEntity> repositories = LongStream.rangeClosed(1, 1_000)
                .mapToObj(IndexServiceTests::createRepository)
                .toList();

        when(repositoryIndexService.search("数据结构")).thenReturn(indexResults);
        when(repositoryMapper.selectByIdsInOrder(anyList())).thenReturn(repositories);

        List<RepositoryEntity> result = indexService.search("数据结构");

        assertEquals(IndexService.MAX_RESULT_COUNT, result.size());
        assertEquals(1L, result.get(0).getId());
        assertEquals(1_000L, result.get(result.size() - 1).getId());
        verify(repositoryIndexService).search("数据结构");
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
