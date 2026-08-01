package com.searchengine.gitee;

import com.fasterxml.jackson.databind.JsonNode;
import com.searchengine.gitee.config.GiteeApiProperties;
import com.searchengine.gitee.model.GiteeRepository;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.function.Function;

/**
 * 基于 Gitee V5 REST 接口的 {@link GiteeApi} 实现。
 */
@Component
public class GiteeRestApi implements GiteeApi {

    /** HTTP 调用客户端。 */
    private final RestClient restClient;

    /** Gitee 接口配置。 */
    private final GiteeApiProperties properties;

    /** 串行控制 Gitee 请求间隔，避免批量抓取时过快触发限流。 */
    private final Object requestRateMonitor = new Object();

    /** 上一次实际发出 HTTP 请求的单调时钟时间。 */
    private long lastRequestNanos;

    /**
     * 创建 Gitee REST 客户端。
     *
     * @param restClientBuilder Spring 提供的 HTTP 客户端构建器
     * @param properties Gitee 接口配置
     */
    public GiteeRestApi(RestClient.Builder restClientBuilder, GiteeApiProperties properties) {
        this.restClient = restClientBuilder
                .baseUrl(removeTrailingSlash(properties.getBaseUrl()))
                .build();
        this.properties = properties;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<String> searchUsernames(String keyword) {
        requireText(keyword, "用户搜索关键字不能为空");
        return fetchAllPages(page -> requestList("/search/users", page, builder -> builder.queryParam("q", keyword)))
                .stream()
                .map(user -> user.path("login").asText())
                .filter(StringUtils::hasText)
                .toList();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<GiteeRepository> getUserRepositories(String username) {
        requireText(username, "用户名不能为空");
        return fetchAllPages(page -> requestList("/users/" + username + "/repos", page,
                builder -> builder))
                .stream()
                .map(this::toRepository)
                .toList();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<GiteeRepository> getOrganizationRepositories(String organization) {
        requireText(organization, "组织名称不能为空");
        return fetchAllPages(page -> requestList("/orgs/" + organization + "/repos", page,
                builder -> builder))
                .stream()
                .map(this::toRepository)
                .toList();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public GiteeRepository getRepositoryReadme(String owner, String repository) {
        requireText(owner, "仓库所有者名称不能为空");
        requireText(repository, "仓库名称不能为空");

        try {
            waitForRequestSlot();
            JsonNode readme = restClient.get()
                    .uri(buildUri("/repos/" + owner + "/" + repository + "/readme", builder -> builder))
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(JsonNode.class);

            String content = readme == null ? "" : readme.path("content").asText("");
            return createReadmeRepository(owner, repository,
                    decodeReadme(content, readme == null ? "" : readme.path("encoding").asText()));
        } catch (HttpClientErrorException.NotFound exception) {
            // 仓库未创建 README 时使用空字符串，避免中断全量仓库同步。
            return createReadmeRepository(owner, repository, "");
        }
    }

    /**
     * 创建包含 README 正文的仓库对象。
     *
     * @param owner 仓库所有者名称
     * @param repository 仓库名称
     * @param readme README 正文
     * @return 仓库对象
     */
    private GiteeRepository createReadmeRepository(String owner, String repository, String readme) {
        return new GiteeRepository(
                owner + "/" + repository,
                "https://gitee.com/" + owner + "/" + repository,
                readme,
                null);
    }

    /**
     * 逐页读取列表，直到读取到不足一页的数据为止。
     *
     * @param pageFetcher 单页数据获取函数
     * @return 所有页合并后的数据
     */
    private List<JsonNode> fetchAllPages(Function<Integer, List<JsonNode>> pageFetcher) {
        List<JsonNode> result = new ArrayList<>();
        int page = 1;
        List<JsonNode> currentPage;
        do {
            currentPage = pageFetcher.apply(page++);
            result.addAll(currentPage);
        } while (currentPage.size() == properties.getPageSize());
        return result;
    }

    /**
     * 调用一个分页列表接口。
     *
     * @param path 接口路径
     * @param page 页码
     * @param uriCustomizer 请求参数构建逻辑
     * @return 当前页数据
     */
    private List<JsonNode> requestList(String path, int page,
                                       Function<UriComponentsBuilder, UriComponentsBuilder> uriCustomizer) {
        waitForRequestSlot();
        JsonNode response;
        try {
            response = restClient.get()
                    .uri(buildUri(path, builder -> uriCustomizer.apply(builder)
                            .queryParam("page", page)
                            .queryParam("per_page", properties.getPageSize())))
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (HttpClientErrorException.NotFound exception) {
            // 用户接口找不到同名账号时返回空列表，使上层能够继续尝试组织接口。
            return List.of();
        }

        if (response == null || !response.isArray()) {
            return List.of();
        }

        List<JsonNode> result = new ArrayList<>();
        response.forEach(result::add);
        return result;
    }

    /**
     * 等待到下一个允许请求的时间点。批量任务当前是单线程，此处同步也能保护未来的并发调用。
     */
    private void waitForRequestSlot() {
        long delayNanos = properties.getRequestDelayMs() * 1_000_000L;
        if (delayNanos <= 0) {
            return;
        }

        synchronized (requestRateMonitor) {
            long remainingNanos = delayNanos - (System.nanoTime() - lastRequestNanos);
            if (lastRequestNanos != 0 && remainingNanos > 0) {
                try {
                    long millis = remainingNanos / 1_000_000L;
                    int nanos = (int) (remainingNanos % 1_000_000L);
                    Thread.sleep(millis, nanos);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("等待 Gitee 请求限速间隔时被中断", exception);
                }
            }
            lastRequestNanos = System.nanoTime();
        }
    }

    /**
     * 构造带有可选访问令牌的请求地址。
     *
     * @param path 接口路径
     * @param customizer 查询参数构建逻辑
     * @return 请求地址
     */
    private String buildUri(String path, Function<UriComponentsBuilder, UriComponentsBuilder> customizer) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromPath(path);
        customizer.apply(builder);
        if (StringUtils.hasText(properties.getAccessToken())) {
            builder.queryParam("access_token", properties.getAccessToken());
        }
        return builder.buildAndExpand().encode().toUriString();
    }

    /**
     * 将 Gitee 原始仓库 JSON 转换为受限字段的业务对象。
     *
     * @param source Gitee 返回的仓库数据
     * @return 精简后的仓库对象
     */
    private GiteeRepository toRepository(JsonNode source) {
        return new GiteeRepository(
                source.path("full_name").asText(),
                source.path("html_url").asText(),
                null,
                source.hasNonNull("id") ? source.get("id").asLong() : null);
    }

    /**
     * 将 Base64 编码的 README 内容还原为 UTF-8 文本。
     *
     * @param content README 原始内容
     * @param encoding Gitee 返回的内容编码
     * @return README 正文
     */
    private String decodeReadme(String content, String encoding) {
        if (!StringUtils.hasText(content)) {
            return "";
        }
        if (!"base64".equalsIgnoreCase(encoding)) {
            return content;
        }
        return new String(Base64.getMimeDecoder().decode(content), StandardCharsets.UTF_8);
    }

    /**
     * 校验必填文本参数。
     *
     * @param value 参数值
     * @param message 参数为空时的提示
     */
    private void requireText(String value, String message) {
        if (!StringUtils.hasText(value)) {
            throw new IllegalArgumentException(message);
        }
    }

    /**
     * 移除地址末尾的斜杠，避免拼接请求路径时出现双斜杠。
     *
     * @param value 原始地址
     * @return 规范化后的地址
     */
    private String removeTrailingSlash(String value) {
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }
}
