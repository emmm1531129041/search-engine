package com.searchengine;

import com.searchengine.repository.entity.RepositoryEntity;
import com.searchengine.repository.mapper.RepositoryMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 仓库 Mapper 的数据库集成测试。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Transactional
class RepositoryMapperIntegrationTests {

    /** 仓库表数据访问接口。 */
    @Autowired
    private RepositoryMapper repositoryMapper;

    /**
     * 验证仓库信息能够成功插入并通过主键查询。
     */
    @Test
    void shouldInsertRepository() {
        RepositoryEntity repository = new RepositoryEntity();
        repository.setFullName("codex/search-engine-test");
        repository.setHtmlUrl("https://gitee.com/codex/search-engine-test");
        repository.setReadme("# Search Engine\n\n这是一条数据库插入测试数据。");
        repository.setRepositoryId(System.currentTimeMillis());

        int affectedRows = repositoryMapper.insert(repository);

        assertEquals(1, affectedRows, "应成功插入一条仓库记录");
        assertNotNull(repository.getId(), "数据库应回填自增主键");

        RepositoryEntity savedRepository = repositoryMapper.selectById(repository.getId());
        assertNotNull(savedRepository, "应能根据主键查询到刚插入的仓库");
        assertEquals(repository.getFullName(), savedRepository.getFullName());
        assertEquals(repository.getHtmlUrl(), savedRepository.getHtmlUrl());
        assertEquals(repository.getReadme(), savedRepository.getReadme());
        assertEquals(repository.getRepositoryId(), savedRepository.getRepositoryId());

        System.out.println(repository.getId());
    }

    /**
     * 验证批量查询结果严格保持传入主键的排列顺序。
     */
    @Test
    void shouldSelectRepositoriesInTheSameOrderAsIds() {
        RepositoryEntity firstRepository = insertRepository("codex/first-order-test");
        RepositoryEntity secondRepository = insertRepository("codex/second-order-test");

        List<RepositoryEntity> repositories = repositoryMapper.selectByIdsInOrder(
                List.of(secondRepository.getId(), firstRepository.getId()));

        assertEquals(2, repositories.size());
        assertEquals(secondRepository.getId(), repositories.get(0).getId());
        assertEquals(firstRepository.getId(), repositories.get(1).getId());
        assertTrue(repositoryMapper.selectByIdsInOrder(List.of()).isEmpty(),
                "空主键列表应返回空结果");
    }

    /**
     * 插入一条用于顺序查询测试的仓库。
     *
     * @param fullName 仓库完整名称
     * @return 已回填数据库主键的仓库
     */
    private RepositoryEntity insertRepository(String fullName) {
        RepositoryEntity repository = new RepositoryEntity();
        repository.setFullName(fullName);
        repository.setHtmlUrl("https://gitee.com/" + fullName);
        repository.setReadme("# Mapper 顺序查询测试");
        repository.setRepositoryId(System.nanoTime());
        repositoryMapper.insert(repository);
        return repository;
    }
}
