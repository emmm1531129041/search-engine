package com.searchengine.index;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Arrays;
import java.util.List;

/**
 * Python 语义搜索 HTTP 客户端。
 */
@Component
public class SemanticSearchClient {

    /** Python 语义搜索 REST 客户端。 */
    private final RestClient restClient;

    /**
     * 创建 Python 语义搜索客户端。
     *
     * @param restClientBuilder Spring REST 客户端构建器
     * @param baseUrl Python 服务地址
     */
    public SemanticSearchClient(
            RestClient.Builder restClientBuilder,
            @Value("${semantic.search.base-url:http://localhost:8080}") String baseUrl) {
        this.restClient = restClientBuilder.baseUrl(baseUrl).build();
    }

    /**
     * 使用 q 参数调用 Python GET 接口。
     *
     * @param query 搜索关键词
     * @return 按语义相似度排列的结果
     */
    public List<SemanticSearchResult> search(String query) {
        SemanticSearchResult[] response = restClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/")
                        .queryParam("q", query)
                        .build())
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(SemanticSearchResult[].class);
        return response == null ? List.of() : Arrays.asList(response);
    }
}
