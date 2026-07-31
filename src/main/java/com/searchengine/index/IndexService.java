package com.searchengine.index;

import com.searchengine.repository.entity.RepositoryEntity;
import com.searchengine.repository.mapper.RepositoryMapper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 面向 HTTP 接口的仓库索引搜索服务。
 */
@Service
public class IndexService {

    /** 单次搜索最多返回的仓库数量。 */
    public static final int MAX_RESULT_COUNT = 1_000;

    /** 底层倒排索引服务。 */
    private final RepositoryIndexService repositoryIndexService;

    /** 仓库数据访问接口。 */
    private final RepositoryMapper repositoryMapper;

    /**
     * 创建仓库索引搜索服务。
     *
     * @param repositoryIndexService 底层倒排索引服务
     * @param repositoryMapper 仓库数据访问接口
     */
    public IndexService(RepositoryIndexService repositoryIndexService, RepositoryMapper repositoryMapper) {
        this.repositoryIndexService = repositoryIndexService;
        this.repositoryMapper = repositoryMapper;
    }

    /**
     * 根据关键词搜索仓库，并保持倒排索引给出的相关度顺序。
     *
     * @param query 搜索关键词
     * @return 最多 1000 条仓库信息
     */
    public List<RepositoryEntity> search(String query) {
        if (!StringUtils.hasText(query)) {
            return List.of();
        }

        List<Long> repositoryIds = repositoryIndexService.search(query).stream()
                .limit(MAX_RESULT_COUNT)
                .map(RepositorySearchResult::documentId)
                .toList();
        if (repositoryIds.isEmpty()) {
            return List.of();
        }

        return repositoryMapper.selectByIdsInOrder(repositoryIds);
    }
}
