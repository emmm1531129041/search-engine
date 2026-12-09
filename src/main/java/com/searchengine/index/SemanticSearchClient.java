package com.searchengine.index;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;

/**
 * Python 语义搜索 HTTP 客户端。
 */
@Component
public class SemanticSearchClient {

    private final RestClient restClient;

    public SemanticSearchClient(
            RestClient.Builder restClientBuilder,
            @Value("${semantic.search.base-url:http://localhost:8080}") String baseUrl,
            @Value("${semantic.search.connect-timeout:3s}") Duration connectTimeout,
            @Value("${semantic.search.read-timeout:30s}") Duration readTimeout) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(readTimeout);
        this.restClient = restClientBuilder
                .requestFactory(requestFactory)
                .baseUrl(baseUrl)
                .build();
    }

    /**
     * 查询 Python 语义服务，同时读取其当前索引身份响应头。
     *
     * @param query 搜索关键词
     * @return 语义结果及其语料、模型指纹
     */
    public SemanticSearchResponse search(String query, int topK) {
        if (topK < 1 || topK > 1_000) {
            throw new IllegalArgumentException("语义检索 topK 必须在 1 到 1000 之间");
        }
        ResponseEntity<SemanticSearchResult[]> response = restClient.get()
                .uri(uriBuilder -> uriBuilder.path("/")
                        .queryParam("q", query)
                        .queryParam("top_k", topK)
                        .build())
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .toEntity(SemanticSearchResult[].class);

        SemanticSearchResult[] body = response.getBody();
        List<SemanticSearchResult> results = body == null ? List.of() : Arrays.asList(body);
        return new SemanticSearchResponse(
                results,
                response.getHeaders().getFirst("X-Index-Corpus-Fingerprint"),
                response.getHeaders().getFirst("X-Index-Model-Fingerprint"));
    }
}
