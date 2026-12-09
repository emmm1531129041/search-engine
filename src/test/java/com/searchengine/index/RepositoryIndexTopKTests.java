package com.searchengine.index;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.searchengine.repository.entity.RepositoryEntity;
import com.searchengine.repository.mapper.RepositoryMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 有界 Top-K 关键词检索测试。
 */
class RepositoryIndexTopKTests {

    @TempDir
    Path temporaryDirectory;

    @BeforeAll
    static void initializeMyBatisEntityMetadata() {
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), "test"),
                RepositoryEntity.class);
    }

    @Test
    void shouldReturnTheSameLeadingResultsWithoutMaterializingTheFullRanking() {
        RepositoryMapper repositoryMapper = mock(RepositoryMapper.class);
        when(repositoryMapper.selectList(any(Wrapper.class))).thenReturn(
                List.of(
                        createRepository(1L, "Redis Redis Redis"),
                        createRepository(2L, "Redis Redis"),
                        createRepository(3L, "Redis")),
                List.of());

        RepositoryIndexProperties properties = new RepositoryIndexProperties();
        properties.setFilePath(temporaryDirectory.resolve("repository-index.bin").toString());
        RepositoryIndexServiceImpl service = new RepositoryIndexServiceImpl(
                repositoryMapper, properties, mock(StopwordService.class));

        assertEquals(3, service.rebuildIndex());

        List<RepositorySearchResult> fullRanking = service.searchWithMetadata("Redis", 100).results();
        List<RepositorySearchResult> topTwo = service.searchWithMetadata("Redis", 2).results();

        assertEquals(3, fullRanking.size());
        assertEquals(List.of(1L, 2L), topTwo.stream()
                .map(RepositorySearchResult::documentId)
                .toList());
        assertEquals(fullRanking.subList(0, 2), topTwo);
    }

    private static RepositoryEntity createRepository(long id, String readme) {
        RepositoryEntity repository = new RepositoryEntity();
        repository.setId(id);
        repository.setReadme(readme);
        return repository;
    }
}
