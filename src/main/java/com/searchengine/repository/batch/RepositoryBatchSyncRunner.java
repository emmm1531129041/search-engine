package com.searchengine.repository.batch;

import com.searchengine.index.RepositoryIndexService;
import com.searchengine.repository.entity.RepositoryEntity;
import com.searchengine.repository.service.RepositorySyncService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 按用户清单串行同步 Gitee 仓库，并通过进度文件支持失败后继续执行。
 */
@Component
@Order(100)
public class RepositoryBatchSyncRunner implements ApplicationRunner {

    private static final Logger LOGGER = LoggerFactory.getLogger(RepositoryBatchSyncRunner.class);

    private final RepositorySyncService repositorySyncService;
    private final RepositoryIndexService repositoryIndexService;
    private final RepositoryBatchSyncProperties properties;

    public RepositoryBatchSyncRunner(
            RepositorySyncService repositorySyncService,
            RepositoryIndexService repositoryIndexService,
            RepositoryBatchSyncProperties properties) {
        this.repositorySyncService = repositorySyncService;
        this.repositoryIndexService = repositoryIndexService;
        this.properties = properties;
    }

    /**
     * 批量任务默认关闭，只有显式设置 gitee.batch.enabled=true 才会执行。
     *
     * @param args Spring Boot 启动参数
     */
    @Override
    public void run(ApplicationArguments args) {
        if (!properties.isEnabled()) {
            return;
        }

        Path userFile = Path.of(properties.getUserFile())
                .toAbsolutePath()
                .normalize();
        Path progressFile = Path.of(properties.getProgressFile())
                .toAbsolutePath()
                .normalize();
        LinkedHashSet<String> users = readEntries(userFile, true);
        Set<String> completedUsers = readEntries(progressFile, false);
        List<String> failedUsers = new ArrayList<>();
        int newlyCompleted = 0;

        LOGGER.info("开始批量同步 Gitee 仓库：用户总数={}，已完成={}", users.size(), completedUsers.size());
        for (String user : users) {
            if (completedUsers.contains(user)) {
                LOGGER.info("跳过已完成用户：{}", user);
                continue;
            }

            if (syncWithRetry(user)) {
                appendProgress(progressFile, user);
                completedUsers.add(user);
                newlyCompleted++;
            } else {
                failedUsers.add(user);
            }
            sleep(properties.getUserDelayMs(), "等待下一个 Gitee 用户同步时被中断");
        }

        if (newlyCompleted > 0 && properties.isRebuildJavaIndex()) {
            int indexedDocuments = repositoryIndexService.rebuildIndex();
            LOGGER.info("Java 倒排索引重建完成：文档数={}", indexedDocuments);
        }

        if (!failedUsers.isEmpty()) {
            throw new IllegalStateException("以下 Gitee 用户同步失败，可再次启动继续处理: " + failedUsers);
        }
        LOGGER.info("Gitee 批量同步完成：本次新增完成用户数={}", newlyCompleted);
    }

    /**
     * 同步单个用户，失败时按照配置进行有限次数重试。
     */
    private boolean syncWithRetry(String user) {
        for (int attempt = 1; attempt <= properties.getMaxRetries(); attempt++) {
            try {
                List<RepositoryEntity> repositories = repositorySyncService.syncRepositories(user);
                LOGGER.info("用户同步成功：user={}，仓库数={}，attempt={}", user, repositories.size(), attempt);
                return true;
            } catch (RuntimeException exception) {
                LOGGER.warn("用户同步失败：user={}，attempt={}/{}，原因={}",
                        user, attempt, properties.getMaxRetries(), exception.getMessage());
                if (attempt < properties.getMaxRetries()) {
                    sleep(properties.getRetryDelayMs(), "等待 Gitee 用户同步重试时被中断");
                }
            }
        }
        return false;
    }

    /**
     * 读取清单或进度文件，忽略空行和以 # 开头的注释，并保持首次出现顺序。
     */
    private LinkedHashSet<String> readEntries(Path path, boolean required) {
        if (!Files.exists(path)) {
            if (required) {
                throw new IllegalStateException("Gitee 用户清单不存在: " + path);
            }
            return new LinkedHashSet<>();
        }
        try {
            LinkedHashSet<String> entries = new LinkedHashSet<>();
            Files.readAllLines(path, StandardCharsets.UTF_8).stream()
                    .map(String::trim)
                    .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                    .forEach(entries::add);
            return entries;
        } catch (IOException exception) {
            throw new UncheckedIOException("读取 Gitee 批量同步文件失败: " + path, exception);
        }
    }

    /**
     * 成功处理一个用户后立即持久化进度，异常退出时无需重新处理已完成用户。
     */
    private void appendProgress(Path progressFile, String user) {
        try {
            Path parent = progressFile.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(progressFile, user + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException exception) {
            throw new UncheckedIOException("写入 Gitee 批量同步进度失败: " + progressFile, exception);
        }
    }

    /**
     * 执行可中断等待，并在收到中断信号后保留线程中断状态。
     */
    private void sleep(long delayMs, String message) {
        if (delayMs <= 0) {
            return;
        }
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(message, exception);
        }
    }
}
