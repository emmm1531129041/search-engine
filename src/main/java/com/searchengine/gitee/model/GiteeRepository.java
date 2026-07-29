package com.searchengine.gitee.model;

/**
 * 面向业务层的 Gitee 仓库信息，只保留检索所需字段。
 *
 * @param fullName 仓库完整名称
 * @param htmlUrl 仓库网页地址
 * @param readme 仓库 README 正文；列表查询时为空
 * @param repositoryId 仓库唯一标识
 */
public record GiteeRepository(
        String fullName,
        String htmlUrl,
        String readme,
        Long repositoryId) {
}
