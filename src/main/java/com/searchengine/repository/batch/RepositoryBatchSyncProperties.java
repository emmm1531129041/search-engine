package com.searchengine.repository.batch;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Gitee 用户仓库批量同步配置。
 */
@Component
@ConfigurationProperties(prefix = "gitee.batch")
public class RepositoryBatchSyncProperties {

    /** 是否在 Spring Boot 启动完成后执行批量同步。 */
    private boolean enabled;

    /** 每行一个 Gitee 用户名或组织名的 UTF-8 文件。 */
    private String userFile = "config/gitee-users.txt";

    /** 已成功处理用户的断点进度文件。 */
    private String progressFile = "data/gitee-sync-progress.txt";

    /** 单个用户同步失败后的最大尝试次数。 */
    private int maxRetries = 3;

    /** 同一个用户两次重试之间的等待毫秒数。 */
    private long retryDelayMs = 5_000;

    /** 两个用户处理之间的等待毫秒数。 */
    private long userDelayMs = 1_000;

    /** 完成新数据同步后是否重建 Java 倒排索引。 */
    private boolean rebuildJavaIndex = true;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getUserFile() {
        return userFile;
    }

    public void setUserFile(String userFile) {
        this.userFile = userFile;
    }

    public String getProgressFile() {
        return progressFile;
    }

    public void setProgressFile(String progressFile) {
        this.progressFile = progressFile;
    }

    public int getMaxRetries() {
        return Math.max(1, maxRetries);
    }

    public void setMaxRetries(int maxRetries) {
        this.maxRetries = maxRetries;
    }

    public long getRetryDelayMs() {
        return Math.max(0, retryDelayMs);
    }

    public void setRetryDelayMs(long retryDelayMs) {
        this.retryDelayMs = retryDelayMs;
    }

    public long getUserDelayMs() {
        return Math.max(0, userDelayMs);
    }

    public void setUserDelayMs(long userDelayMs) {
        this.userDelayMs = userDelayMs;
    }

    public boolean isRebuildJavaIndex() {
        return rebuildJavaIndex;
    }

    public void setRebuildJavaIndex(boolean rebuildJavaIndex) {
        this.rebuildJavaIndex = rebuildJavaIndex;
    }
}
