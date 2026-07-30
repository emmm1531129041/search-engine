package com.searchengine.repository.service;

import com.searchengine.repository.entity.RepositoryEntity;

import java.util.List;

/**
 * Gitee 仓库同步服务。
 */
public interface RepositorySyncService {

    /**
     * 获取指定用户或组织的全部仓库，补齐 README 后批量保存到数据库。
     *
     * @param username Gitee 用户名或组织名称
     * @return 已保存的仓库列表
     */
    List<RepositoryEntity> syncRepositories(String username);
}
