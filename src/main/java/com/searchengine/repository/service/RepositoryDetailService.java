package com.searchengine.repository.service;

import com.searchengine.repository.entity.RepositoryEntity;
import com.searchengine.repository.mapper.RepositoryMapper;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * 仓库详情查询服务。
 */
@Service
public class RepositoryDetailService {

    /** 仓库数据访问接口。 */
    private final RepositoryMapper repositoryMapper;

    /**
     * 创建仓库详情服务。
     *
     * @param repositoryMapper 仓库数据访问接口
     */
    public RepositoryDetailService(RepositoryMapper repositoryMapper) {
        this.repositoryMapper = repositoryMapper;
    }

    /**
     * 按数据库主键查询完整仓库信息。
     *
     * @param id 数据库主键
     * @return 仓库详情；不存在时为空
     */
    public Optional<RepositoryEntity> findById(Long id) {
        return Optional.ofNullable(repositoryMapper.selectById(id));
    }
}
