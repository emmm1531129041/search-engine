package com.searchengine.index;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.searchengine.repository.entity.RepositoryEntity;
import com.searchengine.repository.mapper.RepositoryMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 验证 Java 倒排索引使用与 Python FAISS 构建端相同的语料指纹编码。
 */
class RepositoryIndexFingerprintTests {

    private static final String EXPECTED_FINGERPRINT =
            "6bfa757807c5e633f6fb5ce54a2b70faf4c63ed0db331b3e878a91a7b76382ae";

    @TempDir
    Path temporaryDirectory;

    @Test
    void shouldGenerateSharedFingerprintAndPersistItWithIndex() {
        RepositoryMapper repositoryMapper = mock(RepositoryMapper.class);
        RepositoryEntity first = createRepository(1L, "# Java\nSpring Boot");
        RepositoryEntity second = createRepository(9L, "Redis 与 MySQL");
        when(repositoryMapper.selectList(any(Wrapper.class)))
                .thenReturn(List.of(first, second), List.of());

        RepositoryIndexProperties properties = new RepositoryIndexProperties();
        properties.setFilePath(temporaryDirectory.resolve("repository-index.bin").toString());

        RepositoryIndexServiceImpl service = new RepositoryIndexServiceImpl(
                repositoryMapper, properties, mock(StopwordService.class));

        assertEquals(2, service.rebuildIndex());
        assertEquals(EXPECTED_FINGERPRINT,
                service.searchWithMetadata("Java").corpusFingerprint());

        RepositoryIndexServiceImpl restoredService = new RepositoryIndexServiceImpl(
                mock(RepositoryMapper.class), properties, mock(StopwordService.class));
        restoredService.loadIndex();

        assertEquals(EXPECTED_FINGERPRINT,
                restoredService.searchWithMetadata("Java").corpusFingerprint());
    }

    private static RepositoryEntity createRepository(long id, String readme) {
        RepositoryEntity repository = new RepositoryEntity();
        repository.setId(id);
        repository.setReadme(readme);
        return repository;
    }
}
