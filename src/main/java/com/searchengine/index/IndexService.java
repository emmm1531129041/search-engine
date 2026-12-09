package com.searchengine.index;

import com.searchengine.repository.entity.RepositoryEntity;
import com.searchengine.repository.mapper.RepositoryMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClientException;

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

    private static final Logger LOGGER = LoggerFactory.getLogger(IndexService.class);

    /** 底层倒排索引服务。 */
    private final RepositoryIndexService repositoryIndexService;

    /** 仓库数据访问接口。 */
    private final RepositoryMapper repositoryMapper;

    /** Python 语义搜索客户端。 */
    private final SemanticSearchClient semanticSearchClient;

    public IndexService(
            RepositoryIndexService repositoryIndexService,
            RepositoryMapper repositoryMapper,
            SemanticSearchClient semanticSearchClient) {
        this.repositoryIndexService = repositoryIndexService;
        this.repositoryMapper = repositoryMapper;
        this.semanticSearchClient = semanticSearchClient;
    }

    /**
     * 根据关键词搜索仓库。只有两路索引的 README 语料指纹一致时才执行交集融合。
     * Python 服务不可用或索引身份不一致时，安全回退到 Java 关键词结果。
     *
     * @param query 搜索关键词
     * @return 最多 1000 条仓库信息
     */
    public List<RepositoryEntity> search(String query) {
        if (!StringUtils.hasText(query)) {
            return List.of();
        }

        RepositoryIndexSearchResponse keywordResponse = repositoryIndexService.searchWithMetadata(query);
        List<Long> indexIds = keywordResponse.results().stream()
                .limit(MAX_RESULT_COUNT)
                .map(RepositorySearchResult::documentId)
                .distinct()
                .toList();
        if (indexIds.isEmpty()) {
            return List.of();
        }

        SemanticSearchResponse semanticResponse;
        try {
            semanticResponse = semanticSearchClient.search(query);
        } catch (RestClientException exception) {
            LOGGER.warn("Python 语义搜索服务不可用，当前请求回退到 Java 关键词检索", exception);
            return repositoryMapper.selectByIdsInOrder(indexIds);
        }

        String javaCorpusFingerprint = keywordResponse.corpusFingerprint();
        if (!StringUtils.hasText(javaCorpusFingerprint)
                || !javaCorpusFingerprint.equals(semanticResponse.corpusFingerprint())) {
            LOGGER.warn(
                    "Java 与 Python README 语料指纹不一致，停用双路交集并回退到关键词检索。java={}, python={}",
                    javaCorpusFingerprint,
                    semanticResponse.corpusFingerprint());
            return repositoryMapper.selectByIdsInOrder(indexIds);
        }

        // Python 返回顺序即语义相关度顺序，只提取数据库仓库主键。
        List<Long> semanticIds = semanticResponse.results().stream()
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
