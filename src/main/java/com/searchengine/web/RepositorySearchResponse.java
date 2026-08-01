package com.searchengine.web;

import com.searchengine.repository.entity.RepositoryEntity;

import java.util.regex.Pattern;

/**
 * 搜索结果摘要，避免在仓库列表中返回完整 README。
 *
 * @param id 数据库主键
 * @param fullName 仓库完整名称
 * @param htmlUrl 仓库网页地址
 * @param readmeSnippet README 摘要
 * @param repositoryId Gitee 仓库唯一标识
 */
public record RepositorySearchResponse(
        Long id,
        String fullName,
        String htmlUrl,
        String readmeSnippet,
        Long repositoryId) {

    /** README 摘要最多保留的 Unicode 字符数。 */
    private static final int MAX_SNIPPET_LENGTH = 300;

    /** 连续空白字符清理规则。 */
    private static final Pattern WHITESPACE_PATTERN = Pattern.compile("\\s+");

    /**
     * 将数据库实体转换为搜索结果摘要。
     *
     * @param repository 仓库实体
     * @return 搜索响应对象
     */
    public static RepositorySearchResponse from(RepositoryEntity repository) {
        return new RepositorySearchResponse(
                repository.getId(),
                repository.getFullName(),
                repository.getHtmlUrl(),
                createSnippet(repository.getReadme()),
                repository.getRepositoryId());
    }

    /**
     * 清理 README 空白并按 Unicode 字符安全截断。
     *
     * @param readme README 正文
     * @return 最长 300 个字符的摘要
     */
    private static String createSnippet(String readme) {
        if (readme == null || readme.isBlank()) {
            return "";
        }

        String normalizedReadme = WHITESPACE_PATTERN.matcher(readme).replaceAll(" ").trim();
        if (normalizedReadme.codePointCount(0, normalizedReadme.length()) <= MAX_SNIPPET_LENGTH) {
            return normalizedReadme;
        }

        int endIndex = normalizedReadme.offsetByCodePoints(0, MAX_SNIPPET_LENGTH);
        return normalizedReadme.substring(0, endIndex) + "…";
    }
}
