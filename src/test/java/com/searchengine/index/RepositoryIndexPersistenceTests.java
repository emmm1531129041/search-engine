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
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * BM25 文档长度持久化与重载测试。
 */
class RepositoryIndexPersistenceTests {

    @TempDir
    Path temporaryDirectory;

    @BeforeAll
    static void initializeMyBatisEntityMetadata() {
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), "test"),
                RepositoryEntity.class);
    }

    @Test
    void shouldPersistDocumentLengthsAndReproduceBm25RankingAfterReload() {
        RepositoryMapper repositoryMapper = mock(RepositoryMapper.class);
        String longReadme = "Redis Redis " + IntStream.range(0, 100)
                .mapToObj(ignored -> "Java")
                .collect(Collectors.joining(" "));
        when(repositoryMapper.selectList(any(Wrapper.class))).thenReturn(
                List.of(
                        createRepository(1L, "Redis Redis"),
                        createRepository(2L, longReadme),
                        createRepository(3L, "Java")),
                List.of());

        RepositoryIndexProperties properties = new RepositoryIndexProperties();
        properties.setFilePath(temporaryDirectory.resolve("repository-index-v4.bin").toString());
        RepositoryIndexServiceImpl builder = new RepositoryIndexServiceImpl(
                repositoryMapper, properties, mock(StopwordService.class));

        assertEquals(3, builder.rebuildIndex());
        RepositoryIndexSearchResponse builtResponse = builder.searchWithMetadata("Redis", 10);

        assertEquals(2, builtResponse.results().size());
        assertEquals(1L, builtResponse.results().get(0).documentId());
        assertTrue(builtResponse.results().get(0).score() > builtResponse.results().get(1).score());

        RepositoryIndexServiceImpl restored = new RepositoryIndexServiceImpl(
                mock(RepositoryMapper.class), properties, mock(StopwordService.class));
        restored.loadIndex();
        RepositoryIndexSearchResponse restoredResponse = restored.searchWithMetadata("Redis", 10);

        assertEquals(builtResponse.corpusFingerprint(), restoredResponse.corpusFingerprint());
        assertEquals(builtResponse.results(), restoredResponse.results());
    }

    private static RepositoryEntity createRepository(long id, String readme) {
        RepositoryEntity repository = new RepositoryEntity();
        repository.setId(id);
        repository.setReadme(readme);
        return repository;
    }
}
