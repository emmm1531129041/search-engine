package com.searchengine.web;

import com.searchengine.repository.entity.RepositoryEntity;
import com.searchengine.repository.service.RepositoryDetailService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 仓库详情 HTTP 接口。
 */
@RestController
@RequestMapping("/repositories")
public class RepositoryController {

    /** 仓库详情查询服务。 */
    private final RepositoryDetailService repositoryDetailService;

    /**
     * 创建仓库详情接口。
     *
     * @param repositoryDetailService 仓库详情查询服务
     */
    public RepositoryController(RepositoryDetailService repositoryDetailService) {
        this.repositoryDetailService = repositoryDetailService;
    }

    /**
     * 获取包含完整 README 的仓库详情。
     *
     * @param id 数据库主键
     * @return 仓库详情；不存在时返回 404
     */
    @GetMapping("/{id}")
    public ResponseEntity<RepositoryEntity> getRepository(@PathVariable("id") Long id) {
        return ResponseEntity.of(repositoryDetailService.findById(id));
    }
}
