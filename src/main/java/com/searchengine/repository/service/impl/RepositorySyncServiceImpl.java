package com.searchengine.repository.service.impl;

import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.searchengine.gitee.GiteeApi;
import com.searchengine.gitee.model.GiteeRepository;
import com.searchengine.repository.entity.RepositoryEntity;
import com.searchengine.repository.mapper.RepositoryMapper;
import com.searchengine.repository.service.RepositorySyncService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Gitee 仓库同步服务的默认实现。
 */
@Service
public class RepositorySyncServiceImpl
        extends ServiceImpl<RepositoryMapper, RepositoryEntity>
        implements RepositorySyncService {

    /** 单条批量 SQL 最多包含的仓库数，避免大量 README 超过 MySQL 报文限制。 */
    private static final int UPSERT_BATCH_SIZE = 50;

    /** Gitee 接口客户端。 */
    private final GiteeApi giteeApi;

    /** 仓库数据访问接口。 */
    private final RepositoryMapper repositoryMapper;

    /**
     * 创建仓库同步服务。
     *
     * @param giteeApi Gitee 接口客户端
     * @param repositoryMapper 仓库数据访问接口
     */
    public RepositorySyncServiceImpl(GiteeApi giteeApi, RepositoryMapper repositoryMapper) {
        this.giteeApi = giteeApi;
        this.repositoryMapper = repositoryMapper;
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
            if (repository.repositoryId() == null) {
                throw new IllegalStateException("Gitee 仓库缺少 repositoryId: " + repository.fullName());
            }
            String repositoryName = extractRepositoryName(repository.fullName());
            String owner = extractRepositoryOwner(repository.fullName(), username);
            GiteeRepository readmeRepository = giteeApi.getRepositoryReadme(owner, repositoryName);
            String readme = readmeRepository == null ? null : readmeRepository.readme();
            entities.add(toEntity(repository, readme));
        }

        if (entities.isEmpty()) {
            return List.of();
        }

        // 根据repositoryId去重的Map
        Map<Long, RepositoryEntity> uniqueRepositories = new LinkedHashMap<>();
        entities.forEach(entity ->
                uniqueRepositories.put(
                        entity.getRepositoryId(),
                        entity)
        );
        // 保存的去重后列表
        List<RepositoryEntity> repositoriesToSave =
                new ArrayList<>(
                        uniqueRepositories.values());

        for (int start = 0;
             start < repositoriesToSave.size();
             start += UPSERT_BATCH_SIZE) {
            int end = Math.min(
                    start + UPSERT_BATCH_SIZE,
                    repositoriesToSave.size());

            repositoryMapper.upsertBatch(
                    repositoriesToSave.subList(start, end));
        }

        //  从待保存List中提取repositoryId
        //→ 使用IN查询数据库
        //→ 获得带有本地id的完整Entity
        //→ 放入Map方便按repositoryId查找
        //→ 按原repositoryIds顺序重新组成List
        //→ 返回结果
        List<Long> repositoryIds = repositoriesToSave.stream()
                .map(RepositoryEntity::getRepositoryId)
                .toList();
        Map<Long, RepositoryEntity> savedRepositories = new LinkedHashMap<>();

        repositoryMapper.selectList(Wrappers.<RepositoryEntity>lambdaQuery()
                        .in(RepositoryEntity::getRepositoryId, repositoryIds))
                .forEach(repository -> savedRepositories.put(repository.getRepositoryId(), repository));

        return repositoryIds.stream()
                .map(repositoryId -> {
                    RepositoryEntity savedRepository = savedRepositories.get(repositoryId);
                    if (savedRepository == null) {
                        throw new IllegalStateException("仓库保存后无法查询: repositoryId=" + repositoryId);
                    }
                    return savedRepository;
                })
                .toList();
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
     * 从仓库完整名称中提取所有者；名称不包含所有者时使用同步入参作为回退。
     *
     * @param fullName 仓库完整名称
     * @param fallbackOwner 回退所有者名称
     * @return 仓库所有者
     */
    private String extractRepositoryOwner(String fullName, String fallbackOwner) {
        if (!StringUtils.hasText(fullName)) {
            return fallbackOwner;
        }
        int separatorIndex = fullName.indexOf('/');
        return separatorIndex > 0 ? fullName.substring(0, separatorIndex) : fallbackOwner;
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
