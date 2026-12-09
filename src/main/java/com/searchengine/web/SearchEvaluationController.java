package com.searchengine.web;

import com.searchengine.index.IndexService;
import com.searchengine.index.SearchDiagnostics;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * 本地检索质量评测接口。默认关闭，避免将内部候选列表暴露到公开环境。
 */
@RestController
@RequestMapping("/search/evaluation")
@ConditionalOnProperty(prefix = "search.evaluation", name = "enabled", havingValue = "true")
public class SearchEvaluationController {

    private static final int MAX_QUERY_LENGTH = 512;

    private final IndexService indexService;

    public SearchEvaluationController(IndexService indexService) {
        this.indexService = indexService;
    }

    /**
     * 返回关键词、语义和 RRF 候选列表，供人工相关性标注使用。
     */
    @GetMapping("/candidates")
    public SearchDiagnostics candidates(@RequestParam("query") String query) {
        if (!StringUtils.hasText(query)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "查询内容不能为空");
        }
        if (query.length() > MAX_QUERY_LENGTH) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "查询内容不能超过 " + MAX_QUERY_LENGTH + " 个字符");
        }
        return indexService.inspectCandidates(query);
    }
}
