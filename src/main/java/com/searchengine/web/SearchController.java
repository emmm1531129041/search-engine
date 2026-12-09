package com.searchengine.web;

import com.searchengine.index.IndexService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * 代码仓库搜索 HTTP 接口。
 */
@RestController
@RequestMapping("/search")
public class SearchController {

    /** 与 Python 语义服务保持一致的最大查询长度。 */
    private static final int MAX_QUERY_LENGTH = 512;

    /** 仓库索引搜索服务。 */
    private final IndexService indexService;

    /**
     * 创建代码仓库搜索接口。
     *
     * @param indexService 仓库索引搜索服务
     */
    public SearchController(IndexService indexService) {
        this.indexService = indexService;
    }

    /**
     * 根据关键词搜索代码仓库。
     *
     * @param query 搜索关键词
     * @return 按混合检索排名排列的仓库信息，默认最多 100 条
     */
    @GetMapping
    public List<RepositorySearchResponse> search(@RequestParam("query") String query) {
        if (query.length() > MAX_QUERY_LENGTH) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "查询内容不能超过 " + MAX_QUERY_LENGTH + " 个字符");
        }
        return indexService.search(query).stream()
                .map(RepositorySearchResponse::from)
                .toList();
    }
}
