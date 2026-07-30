package com.searchengine.index;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 仓库倒排索引配置。
 */
@Component
@ConfigurationProperties(prefix = "search.index")
public class RepositoryIndexProperties {

    /** 倒排索引文件路径。 */
    private String filePath = "data/repository-index.bin";

    /** 索引文件读写缓冲区大小。 */
    private int ioBufferSize = 65_536;

    /**
     * 获取索引文件路径。
     *
     * @return 索引文件路径
     */
    public String getFilePath() {
        return filePath;
    }

    /**
     * 设置索引文件路径。
     *
     * @param filePath 索引文件路径
     */
    public void setFilePath(String filePath) {
        this.filePath = filePath;
    }

    /**
     * 获取文件读写缓冲区大小。
     *
     * @return 缓冲区大小
     */
    public int getIoBufferSize() {
        return ioBufferSize;
    }

    /**
     * 设置文件读写缓冲区大小。
     *
     * @param ioBufferSize 缓冲区大小
     */
    public void setIoBufferSize(int ioBufferSize) {
        this.ioBufferSize = ioBufferSize;
    }
}
