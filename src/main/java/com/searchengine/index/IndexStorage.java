package com.searchengine.index;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.io.UncheckedIOException;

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
     * 将索引文件加载到内存；首次启动或文件损坏时从数据库重建。
     * rebuildIndex 会在文件写入成功后直接发布新的内存快照，无需再次读取文件。
     */
    public void loadIndex() {
        try {
            repositoryIndexService.loadIndex();
            LOGGER.info("仓库倒排索引已预加载到内存");
        } catch (UncheckedIOException exception) {
            LOGGER.warn("索引文件不存在、损坏或版本过旧，将从数据库重新构建", exception);
            int documentCount = repositoryIndexService.rebuildIndex();
            LOGGER.info("仓库倒排索引已重新构建并发布到内存，文档数量：{}", documentCount);
        }
    }
}
