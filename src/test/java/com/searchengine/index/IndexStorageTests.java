package com.searchengine.index;

import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * 索引启动预加载测试。
 */
class IndexStorageTests {

    /**
     * 验证应用启动回调会执行 loadIndex 方法。
     */
    @Test
    void shouldLoadIndexWhenApplicationStarts() {
        RepositoryIndexService repositoryIndexService = mock(RepositoryIndexService.class);
        IndexStorage indexStorage = new IndexStorage(repositoryIndexService);

        indexStorage.run(new DefaultApplicationArguments(new String[0]));

        verify(repositoryIndexService).loadIndex();
    }
}
