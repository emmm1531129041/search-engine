package com.searchengine.index;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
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

    public List<SemanticSearchResult> search(String query) {
        SemanticSearchResult[] response = restClient.get()
                .uri(uriBuilder -> uriBuilder.path("/").queryParam("q", query).build())
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(SemanticSearchResult[].class);
        return response == null ? List.of() : Arrays.asList(response);
    }
}
