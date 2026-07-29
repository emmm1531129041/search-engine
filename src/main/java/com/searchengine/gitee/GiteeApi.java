package com.searchengine.gitee;

import com.searchengine.gitee.model.GiteeRepository;

import java.util.List;

/**
 * Gitee 搜索相关接口的抽象，业务代码只依赖此接口而不依赖 HTTP 实现。
 */
public interface GiteeApi {

    /**
     * 按关键字搜索用户并返回全部匹配的用户名。
     *
     * @param keyword 用户搜索关键字
     * @return 用户名列表
     */
    List<String> searchUsernames(String keyword);

    /**
     * 获取指定用户的全部仓库。
     *
     * @param username 用户名
     * @return 仓库列表
     */
    List<GiteeRepository> getUserRepositories(String username);

    /**
     * 获取指定组织的全部仓库。
     *
     * @param organization 组织名称
     * @return 仓库列表
     */
    List<GiteeRepository> getOrganizationRepositories(String organization);

    /**
     * 获取指定仓库的 README，并将正文放入仓库对象的 readme 字段。
     *
     * @param owner 仓库所有者名称
     * @param repository 仓库名称
     * @return 包含 README 的仓库信息
     */
    GiteeRepository getRepositoryReadme(String owner, String repository);
}
