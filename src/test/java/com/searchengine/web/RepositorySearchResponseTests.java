package com.searchengine.web;

import com.searchengine.repository.entity.RepositoryEntity;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 仓库搜索摘要测试。
 */
class RepositorySearchResponseTests {

    /**
     * 验证 README 摘要会清理空白并安全截断到 300 个 Unicode 字符。
     */
    @Test
    void shouldNormalizeAndTruncateReadmeSnippet() {
        RepositoryEntity repository = new RepositoryEntity();
        repository.setReadme("标题\r\n" + "数".repeat(305));

        RepositorySearchResponse response = RepositorySearchResponse.from(repository);

        assertEquals(301, response.readmeSnippet().codePointCount(0, response.readmeSnippet().length()));
        assertTrue(response.readmeSnippet().startsWith("标题 "));
        assertTrue(response.readmeSnippet().endsWith("…"));
    }
}
