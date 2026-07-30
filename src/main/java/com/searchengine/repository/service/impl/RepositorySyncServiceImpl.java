package com.searchengine.repository.service.impl;

import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.searchengine.gitee.GiteeApi;
import com.searchengine.gitee.model.GiteeRepository;
import com.searchengine.repository.entity.RepositoryEntity;
import com.searchengine.repository.mapper.RepositoryMapper;
import com.searchengine.repository.service.RepositorySyncService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Gitee 仓库同步服务的默认实现。
 */
@Service
public class RepositorySyncServiceImpl
        extends ServiceImpl<RepositoryMapper, RepositoryEntity>
        implements RepositorySyncService {

    /** Gitee 接口客户端。 */
    private final GiteeApi giteeApi;

    /**
     * 创建仓库同步服务。
     *
     * @param giteeApi Gitee 接口客户端
     */
    public RepositorySyncServiceImpl(GiteeApi giteeApi) {
        this.giteeApi = giteeApi;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<RepositoryEntity> syncRepositories(String username) {
        if (!StringUtils.hasText(username)) {
            throw new IllegalArgumentException("Gitee 用户名或组织名称不能为空");
        }

        // 优先按用户查询；没有仓库时，再将入参作为组织名称查询。
        List<GiteeRepository> repositories = giteeApi.getUserRepositories(username);
        if (repositories.isEmpty()) {
            repositories = giteeApi.getOrganizationRepositories(username);
        }

        // 使用普通循环顺序获取 README，整个处理过程不会创建额外线程。
        List<RepositoryEntity> entities = new ArrayList<>(repositories.size());
        for (GiteeRepository repository : repositories) {
            String repositoryName = extractRepositoryName(repository.fullName());
            GiteeRepository readmeRepository = giteeApi.getRepositoryReadme(username, repositoryName);
            String readme = readmeRepository == null ? null : readmeRepository.readme();
            entities.add(toEntity(repository, readme));
        }

        // 没有仓库时不执行空批次写入。
        if (!entities.isEmpty()) {
            saveBatch(entities);
        }
        return entities;
    }

    /**
     * 从仓库完整名称中提取仓库名称。
     *
     * @param fullName 格式为“所有者/仓库名”的完整名称
     * @return 仓库名称
     */
    private String extractRepositoryName(String fullName) {
        if (!StringUtils.hasText(fullName)) {
            throw new IllegalArgumentException("仓库完整名称不能为空");
        }
        int separatorIndex = fullName.lastIndexOf('/');
        return separatorIndex >= 0 ? fullName.substring(separatorIndex + 1) : fullName;
    }

    /**
     * 将 Gitee 仓库对象转换为数据库实体。
     *
     * @param repository Gitee 仓库对象
     * @param readme README 正文
     * @return 数据库实体
     */
    private RepositoryEntity toEntity(GiteeRepository repository, String readme) {
        RepositoryEntity entity = new RepositoryEntity();
        entity.setFullName(repository.fullName());
        entity.setHtmlUrl(repository.htmlUrl());
        entity.setReadme(readme);
        entity.setRepositoryId(repository.repositoryId());
        return entity;
    }
}
