package com.searchengine.web;

import com.searchengine.index.IndexService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 代码仓库搜索 HTTP 接口。
 */
@RestController
@RequestMapping("/search")
public class SearchController {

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
     * @return 最多 1000 条仓库信息
     */
    @GetMapping
    public List<RepositorySearchResponse> search(@RequestParam("query") String query) {
        return indexService.search(query).stream()
                .map(RepositorySearchResponse::from)
                .toList();
    }
}
