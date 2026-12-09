package com.searchengine.index;

import com.searchengine.repository.entity.RepositoryEntity;
import com.searchengine.repository.mapper.RepositoryMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClientException;

import java.util.List;

/**
 * 面向 HTTP 接口的仓库混合检索服务。
 */
@Service
public class IndexService {

    private static final Logger LOGGER = LoggerFactory.getLogger(IndexService.class);

    /** 底层倒排索引服务。 */
    private final RepositoryIndexService repositoryIndexService;

    /** 仓库数据访问接口。 */
    private final RepositoryMapper repositoryMapper;

    /** Python 语义搜索客户端。 */
    private final SemanticSearchClient semanticSearchClient;

    private final int candidateDepth;
    private final int rrfK;
    private final double keywordWeight;
    private final double semanticWeight;
    private final int resultLimit;

    /**
     * 供单元测试和无 Spring 场景使用的默认配置。
     */
    public IndexService(
            RepositoryIndexService repositoryIndexService,
            RepositoryMapper repositoryMapper,
            SemanticSearchClient semanticSearchClient) {
        this(repositoryIndexService, repositoryMapper, semanticSearchClient, 100, 60, 1.0, 1.0, 100);
    }

    @Autowired
    public IndexService(
            RepositoryIndexService repositoryIndexService,
            RepositoryMapper repositoryMapper,
            SemanticSearchClient semanticSearchClient,
            @Value("${search.hybrid.candidate-depth:100}") int candidateDepth,
            @Value("${search.hybrid.rrf-k:60}") int rrfK,
            @Value("${search.hybrid.keyword-weight:1.0}") double keywordWeight,
            @Value("${search.hybrid.semantic-weight:1.0}") double semanticWeight,
            @Value("${search.hybrid.result-limit:100}") int resultLimit) {
        if (candidateDepth < 1 || candidateDepth > 1_000
                || rrfK < 1 || resultLimit < 1 || resultLimit > 1_000) {
            throw new IllegalArgumentException("混合检索的候选深度、RRF 常数和结果数量配置非法");
        }
        if (!Double.isFinite(keywordWeight) || keywordWeight < 0
                || !Double.isFinite(semanticWeight) || semanticWeight < 0
                || keywordWeight + semanticWeight <= 0) {
            throw new IllegalArgumentException("混合检索权重必须是有限非负数，且不能同时为 0");
        }
        this.repositoryIndexService = repositoryIndexService;
        this.repositoryMapper = repositoryMapper;
        this.semanticSearchClient = semanticSearchClient;
        this.candidateDepth = candidateDepth;
        this.rrfK = rrfK;
        this.keywordWeight = keywordWeight;
        this.semanticWeight = semanticWeight;
        this.resultLimit = resultLimit;
    }

    /**
     * 使用关键词和语义两个召回通道进行混合检索。
     *
     * <p>两路索引语料指纹一致时使用 RRF 融合排名；Python 服务不可用或索引身份不一致时，
     * 安全回退到关键词结果。即使关键词没有命中，也会尝试语义召回。</p>
     *
     * @param query 搜索关键词或自然语言描述
     * @return 按融合排名排列的仓库信息
     */
    public List<RepositoryEntity> search(String query) {
        if (!StringUtils.hasText(query)) {
            return List.of();
        }

        RepositoryIndexSearchResponse keywordResponse =
                repositoryIndexService.searchWithMetadata(query, candidateDepth);

        SemanticSearchResponse semanticResponse;
        try {
            semanticResponse = semanticSearchClient.search(query, candidateDepth);
        } catch (RestClientException exception) {
            LOGGER.warn("Python 语义搜索服务不可用，当前请求回退到 Java 关键词检索", exception);
            return loadRepositories(keywordResponse.results().stream()
                    .limit(resultLimit)
                    .map(RepositorySearchResult::documentId)
                    .toList());
        }

        String javaCorpusFingerprint = keywordResponse.corpusFingerprint();
        if (!StringUtils.hasText(javaCorpusFingerprint)
                || !javaCorpusFingerprint.equals(semanticResponse.corpusFingerprint())) {
            LOGGER.warn(
                    "Java 与 Python README 语料指纹不一致，停用 RRF 并回退到关键词检索。java={}, python={}",
                    javaCorpusFingerprint,
                    semanticResponse.corpusFingerprint());
            return loadRepositories(keywordResponse.results().stream()
                    .limit(resultLimit)
                    .map(RepositorySearchResult::documentId)
                    .toList());
        }

        List<Long> fusedIds = ReciprocalRankFusion.fuse(
                        keywordResponse.results(),
                        semanticResponse.results(),
                        candidateDepth,
                        rrfK,
                        keywordWeight,
                        semanticWeight,
                        resultLimit)
                .stream()
                .map(FusedSearchResult::documentId)
                .toList();

        return loadRepositories(fusedIds);
    }

    private List<RepositoryEntity> loadRepositories(List<Long> ids) {
        return ids.isEmpty() ? List.of() : repositoryMapper.selectByIdsInOrder(ids);
    }
}
