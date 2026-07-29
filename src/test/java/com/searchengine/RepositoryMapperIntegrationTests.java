package com.searchengine;

import com.searchengine.repository.entity.RepositoryEntity;
import com.searchengine.repository.mapper.RepositoryMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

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
}
