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

    private final RepositoryIndexService repositoryIndexService;
    private final RepositoryMapper repositoryMapper;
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
     * 安全回退到 BM25 关键词结果。即使关键词没有命中，也会尝试语义召回。</p>
     *
     * @param query 搜索关键词或自然语言描述
     * @return 按融合排名排列的仓库信息
     */
    public List<RepositoryEntity> search(String query) {
        if (!StringUtils.hasText(query)) {
            return List.of();
        }

        SearchDiagnostics diagnostics = inspectCandidates(query);
        List<Long> resultIds = diagnostics.semanticAvailable() && diagnostics.corpusConsistent()
                ? diagnostics.fusedCandidateIds()
                : diagnostics.keywordCandidateIds().stream().limit(resultLimit).toList();
        return loadRepositories(resultIds);
    }

    /**
     * 获取两路召回候选和融合结果，用于离线评测及本地检索调试。
     *
     * <p>该方法不会查询仓库详情，避免评测数据混入额外数据库排序逻辑。</p>
     *
     * @param query 搜索关键词或自然语言描述
     * @return 两路候选、语料一致性和 RRF 结果
     */
    public SearchDiagnostics inspectCandidates(String query) {
        if (!StringUtils.hasText(query)) {
            return new SearchDiagnostics(
                    List.of(), List.of(), List.of(), null, null, false, false, candidateDepth);
        }

        RepositoryIndexSearchResponse keywordResponse =
                repositoryIndexService.searchWithMetadata(query, candidateDepth);
        List<Long> keywordIds = keywordResponse.results().stream()
                .map(RepositorySearchResult::documentId)
                .distinct()
                .toList();

        SemanticSearchResponse semanticResponse;
        try {
            semanticResponse = semanticSearchClient.search(query, candidateDepth);
        } catch (RestClientException exception) {
            LOGGER.warn("Python 语义搜索服务不可用，当前请求回退到 Java BM25 检索", exception);
            return new SearchDiagnostics(
                    keywordIds,
                    List.of(),
                    List.of(),
                    keywordResponse.corpusFingerprint(),
                    null,
                    false,
                    false,
                    candidateDepth);
        }

        List<Long> semanticIds = semanticResponse.results().stream()
                .map(SemanticSearchResult::id)
                .filter(id -> id != null)
                .distinct()
                .toList();
        String keywordFingerprint = keywordResponse.corpusFingerprint();
        String semanticFingerprint = semanticResponse.corpusFingerprint();
        boolean corpusConsistent = StringUtils.hasText(keywordFingerprint)
                && keywordFingerprint.equals(semanticFingerprint);

        if (!corpusConsistent) {
            LOGGER.warn(
                    "Java 与 Python README 语料指纹不一致，停用 RRF 并回退到 BM25。java={}, python={}",
                    keywordFingerprint,
                    semanticFingerprint);
            return new SearchDiagnostics(
                    keywordIds,
                    semanticIds,
                    List.of(),
                    keywordFingerprint,
                    semanticFingerprint,
                    true,
                    false,
                    candidateDepth);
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

        return new SearchDiagnostics(
                keywordIds,
                semanticIds,
                fusedIds,
                keywordFingerprint,
                semanticFingerprint,
                true,
                true,
                candidateDepth);
    }

    private List<RepositoryEntity> loadRepositories(List<Long> ids) {
        return ids.isEmpty() ? List.of() : repositoryMapper.selectByIdsInOrder(ids);
    }
}
