package com.searchengine.index;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.io.UncheckedIOException;
import java.nio.file.NoSuchFileException;

/**
 * 倒排索引存储入口，负责在 Java 服务启动期间将索引文件预加载到内存。
 */
@Component
public class IndexStorage implements ApplicationRunner {

    /** 日志记录器。 */
    private static final Logger LOGGER = LoggerFactory.getLogger(IndexStorage.class);

    /** 底层仓库倒排索引服务。 */
    private final RepositoryIndexService repositoryIndexService;

    /**
     * 创建索引存储入口。
     *
     * @param repositoryIndexService 底层仓库倒排索引服务
     */
    public IndexStorage(RepositoryIndexService repositoryIndexService) {
        this.repositoryIndexService = repositoryIndexService;
    }

    /**
     * Spring Boot 启动完成后执行索引预加载。
     *
     * @param args 应用启动参数
     */
    @Override
    public void run(ApplicationArguments args) {
        loadIndex();
    }

    /**
     * 将索引文件加载到内存；首次启动没有索引文件时先从数据库构建，再重新加载。
     */
    public void loadIndex() {
        try {
            repositoryIndexService.loadIndex();
            LOGGER.info("仓库倒排索引已预加载到内存");
        } catch (UncheckedIOException exception) {
            if (!isMissingIndexFile(exception)) {
                throw exception;
            }

            int documentCount = repositoryIndexService.rebuildIndex();
            repositoryIndexService.loadIndex();
            LOGGER.info("未找到索引文件，已从数据库构建并预加载，文档数量：{}", documentCount);
        }
    }

    /**
     * 判断索引读取失败是否由文件不存在导致。
     *
     * @param exception 索引读取异常
     * @return 是否缺少索引文件
     */
    private boolean isMissingIndexFile(UncheckedIOException exception) {
        return exception.getCause() instanceof NoSuchFileException;
    }
}
