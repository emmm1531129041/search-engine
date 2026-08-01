package com.searchengine.gitee;

import com.searchengine.gitee.model.GiteeRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.util.StringUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Gitee 开放接口集成测试。
 *
 * <p>测试会访问真实 Gitee 服务，运行前请设置 GITEE_ACCESS_TOKEN 环境变量。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class GiteeApiIntegrationTests {

    /** 注入面向业务层的 Gitee 接口。 */
    @Autowired
    private GiteeApi giteeApi;

    /**
     * 测试用户搜索接口，"gitee" 是 Gitee 平台上的有效搜索关键词。
     */
    @Test
    void 应能搜索到Gitee用户() {
        requireAccessToken();

        // 使用唯一性较高的账号名，仍验证真实分页接口，同时避免拉取关键词 gitee 的海量结果。
        List<String> usernames = giteeApi.searchUsernames("fengoffer");

        assertFalse(usernames.isEmpty(), "Gitee 用户搜索结果不应为空");
        assertFalse(usernames.stream().anyMatch(String::isBlank), "用户名列表不应包含空值");
    }

    /**
     * 测试用户仓库接口，官方账号 gitee 应有公开仓库。
     */
    @Test
    void 应能获取Gitee用户的全部仓库() {
        requireAccessToken();

        List<GiteeRepository> repositories =
                giteeApi.getUserRepositories("fengoffer");

        // 打印仓库信息
        repositories.forEach(repository -> {
            System.out.println("仓库名称：" + repository.fullName());
            System.out.println("仓库地址：" + repository.htmlUrl());
            System.out.println("仓库ID：" + repository.repositoryId());
            System.out.println("----------------------");
        });

        assertFalse(repositories.isEmpty(), "Gitee 用户仓库列表不应为空");
        assertRepositoriesAreValid(repositories);
    }

    /**
     * 测试组织仓库接口，gitee 是 Gitee 平台的公开组织。
     */
    @Test
    void 应能获取Gitee组织的全部仓库() {
        requireAccessToken();

        List<GiteeRepository> repositories = giteeApi.getOrganizationRepositories("dromara");

        assertFalse(repositories.isEmpty(), "Gitee 组织仓库列表不应为空");
        assertRepositoriesAreValid(repositories);
    }

    /**
     * 验证组织名传给用户仓库接口时返回空列表，使同步服务可以继续回退到组织接口。
     */
    @Test
    void shouldReturnEmptyForOrganizationOnUserEndpoint() {
        requireAccessToken();

        assertTrue(giteeApi.getUserRepositories("dromara").isEmpty());
        assertFalse(giteeApi.getOrganizationRepositories("dromara").isEmpty());
    }

    /**
     * 测试 README 接口，gitee/go-gitee 是 Gitee 提供的公开仓库。
     */
    @Test
    void 应能获取仓库README() {
        requireAccessToken();

        GiteeRepository repository = giteeApi.getRepositoryReadme("SnailClimb", "JavaGuide");

        assertNotNull(repository, "README 查询结果不应为空");
        assertFalse(repository.readme().isBlank(), "README 正文不应为空");
    }

    /**
     * 无令牌时跳过真实网络集成测试，避免普通构建因鉴权或限流失败。
     */
    private void requireAccessToken() {
        assumeTrue(StringUtils.hasText(System.getenv("GITEE_ACCESS_TOKEN")),
                "请先设置 GITEE_ACCESS_TOKEN 环境变量后再运行 Gitee 集成测试");
    }

    /**
     * 验证仓库列表中的必要信息已被正确映射。
     *
     * @param repositories 待校验的仓库列表
     */
    private void assertRepositoriesAreValid(List<GiteeRepository> repositories) {
        assertFalse(repositories.stream().anyMatch(repository ->
                        repository.fullName().isBlank() || repository.htmlUrl().isBlank()),
                "仓库名称和网页地址不应为空");
    }
}
