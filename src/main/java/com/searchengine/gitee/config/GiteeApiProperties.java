package com.searchengine.gitee.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Gitee 开放接口的可配置参数。
 */
@ConfigurationProperties(prefix = "gitee.api")
public class GiteeApiProperties {

    /** Gitee V5 接口根地址。 */
    private String baseUrl = "https://gitee.com/api/v5";

    /** 每页最大拉取数量，Gitee 接口最大值为 100。 */
    private int pageSize = 100;

    /** 可选的 Gitee 访问令牌，用于访问需要授权的资源。 */
    private String accessToken;

    /** 两次 Gitee HTTP 请求之间至少等待的毫秒数。 */
    private long requestDelayMs = 200;

    /**
     * 获取接口根地址。
     *
     * @return 接口根地址
     */
    public String getBaseUrl() {
        return baseUrl;
    }

    /**
     * 设置接口根地址。
     *
     * @param baseUrl 接口根地址
     */
    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    /**
     * 获取单页拉取数量。
     *
     * @return 单页拉取数量
     */
    public int getPageSize() {
        return pageSize;
    }

    /**
     * 设置单页拉取数量。
     *
     * @param pageSize 单页拉取数量
     */
    public void setPageSize(int pageSize) {
        this.pageSize = pageSize;
    }

    /**
     * 获取访问令牌。
     *
     * @return 访问令牌
     */
    public String getAccessToken() {
        return accessToken;
    }

    /**
     * 设置访问令牌。
     *
     * @param accessToken 访问令牌
     */
    public void setAccessToken(String accessToken) {
        this.accessToken = accessToken;
    }

    /**
     * 获取 Gitee 请求的最小间隔。
     *
     * @return 最小间隔毫秒数
     */
    public long getRequestDelayMs() {
        return requestDelayMs;
    }

    /**
     * 设置 Gitee 请求的最小间隔。
     *
     * @param requestDelayMs 最小间隔毫秒数
     */
    public void setRequestDelayMs(long requestDelayMs) {
        this.requestDelayMs = Math.max(0, requestDelayMs);
    }
}
