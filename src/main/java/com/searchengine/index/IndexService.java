package com.searchengine.index;

import com.searchengine.repository.entity.RepositoryEntity;
import com.searchengine.repository.mapper.RepositoryMapper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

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

    /** Python 语义搜索客户端。 */
    private final SemanticSearchClient semanticSearchClient;

    /**
     * 创建仓库索引搜索服务。
     *
     * @param repositoryIndexService 底层倒排索引服务
     * @param repositoryMapper 仓库数据访问接口
     * @param semanticSearchClient Python 语义搜索客户端
     */
    public IndexService(
            RepositoryIndexService repositoryIndexService,
            RepositoryMapper repositoryMapper,
            SemanticSearchClient semanticSearchClient) {
        this.repositoryIndexService = repositoryIndexService;
        this.repositoryMapper = repositoryMapper;
        this.semanticSearchClient = semanticSearchClient;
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

        // 先取倒排索引的前 1000 个文档 ID，作为关键词搜索候选集。
        List<Long> indexIds =
                repositoryIndexService.search(query)
                        .stream()
                        .limit(MAX_RESULT_COUNT)
                        .map(RepositorySearchResult::documentId)
                        .toList();

        // Python 返回顺序即语义相关度顺序，只提取数据库仓库主键。
        List<Long> semanticIds = semanticSearchClient.search(query).stream()
                .map(SemanticSearchResult::id)
                .filter(id -> id != null)
                .toList();

        Set<Long> indexIdSet = new HashSet<>(indexIds);
        Set<Long> seenResultIds = new HashSet<>();
        List<Long> resultIds = semanticIds.stream()
                .filter(indexIdSet::contains)
                .filter(seenResultIds::add)
                .toList();
        if (resultIds.isEmpty()) {
            return List.of();
        }

        return repositoryMapper.selectByIdsInOrder(resultIds);
    }
}
