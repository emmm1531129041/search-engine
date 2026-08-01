package com.searchengine.repository.batch;

import com.searchengine.index.RepositoryIndexService;
import com.searchengine.repository.entity.RepositoryEntity;
import com.searchengine.repository.service.RepositorySyncService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.DefaultApplicationArguments;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Gitee 批量仓库同步任务测试。
 */
class RepositoryBatchSyncRunnerTests {

    @TempDir
    Path temporaryDirectory;

    /**
     * 验证清单去重、进度持久化和重启后断点续传。
     */
    @Test
    void shouldResumeFromPersistedProgressWithoutRepeatingUsers() throws Exception {
        Path usersFile = temporaryDirectory.resolve("users.txt");
        Path progressFile = temporaryDirectory.resolve("progress.txt");
        Files.writeString(usersFile, "# 测试用户\nalice\nbob\nalice\n", StandardCharsets.UTF_8);

        RepositorySyncService syncService = mock(RepositorySyncService.class);
        RepositoryIndexService indexService = mock(RepositoryIndexService.class);
        when(syncService.syncRepositories("alice")).thenReturn(List.of(new RepositoryEntity()));
        when(syncService.syncRepositories("bob")).thenReturn(List.of());
        when(indexService.rebuildIndex()).thenReturn(1);

        RepositoryBatchSyncProperties properties = new RepositoryBatchSyncProperties();
        properties.setEnabled(true);
        properties.setUserFile(usersFile.toString());
        properties.setProgressFile(progressFile.toString());
        properties.setMaxRetries(1);
        properties.setRetryDelayMs(0);
        properties.setUserDelayMs(0);

        RepositoryBatchSyncRunner runner = new RepositoryBatchSyncRunner(syncService, indexService, properties);
        runner.run(new DefaultApplicationArguments());
        runner.run(new DefaultApplicationArguments());

        verify(syncService, times(1)).syncRepositories("alice");
        verify(syncService, times(1)).syncRepositories("bob");
        verify(indexService, times(1)).rebuildIndex();
        assertEquals(List.of("alice", "bob"), Files.readAllLines(progressFile, StandardCharsets.UTF_8));
    }
}
