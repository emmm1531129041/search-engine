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

    /** BM25 词频饱和参数。 */
    private double bm25K1 = 1.2;

    /** BM25 文档长度归一化参数。 */
    private double bm25B = 0.75;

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

    /**
     * 获取 BM25 词频饱和参数。
     */
    public double getBm25K1() {
        return bm25K1;
    }

    /**
     * 设置 BM25 词频饱和参数。
     */
    public void setBm25K1(double bm25K1) {
        this.bm25K1 = bm25K1;
    }

    /**
     * 获取 BM25 文档长度归一化参数。
     */
    public double getBm25B() {
        return bm25B;
    }

    /**
     * 设置 BM25 文档长度归一化参数。
     */
    public void setBm25B(double bm25B) {
        this.bm25B = bm25B;
    }
}
