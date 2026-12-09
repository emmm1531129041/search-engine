package com.searchengine.index;

import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;

import java.io.IOException;
import java.io.UncheckedIOException;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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

    /**
     * 重建方法已经发布内存快照，不应在重建后再次从磁盘读取。
     */
    @Test
    void shouldNotReloadIndexAfterRebuild() {
        RepositoryIndexService repositoryIndexService = mock(RepositoryIndexService.class);
        doThrow(new UncheckedIOException(new IOException("index file missing")))
                .when(repositoryIndexService).loadIndex();
        when(repositoryIndexService.rebuildIndex()).thenReturn(2);

        IndexStorage indexStorage = new IndexStorage(repositoryIndexService);
        indexStorage.loadIndex();

        verify(repositoryIndexService, times(1)).loadIndex();
        verify(repositoryIndexService).rebuildIndex();
    }
}
