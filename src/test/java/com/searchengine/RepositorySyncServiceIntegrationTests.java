package com.searchengine;

import com.searchengine.repository.entity.RepositoryEntity;
import com.searchengine.repository.mapper.RepositoryMapper;
import com.searchengine.repository.service.RepositorySyncService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 仓库同步服务的真实接口与数据库集成测试。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Transactional
class RepositorySyncServiceIntegrationTests {

    /** 仓库同步服务。 */
    @Autowired
    private RepositorySyncService repositorySyncService;

    /** 仓库表数据访问接口。 */
    @Autowired
    private RepositoryMapper repositoryMapper;

    /**
     * 验证 xiaojianzi 的全部仓库能够补齐 README 并批量保存。
     */
    @Test
    void shouldSyncAllRepositoriesForXiaojianzi() {
        List<RepositoryEntity> repositories = repositorySyncService.syncRepositories("xiaojianzi");

        assertFalse(repositories.isEmpty(), "xiaojianzi 的仓库列表不应为空");
        for (RepositoryEntity repository : repositories) {
            assertNotNull(repository.getId(), "批量保存后应回填数据库主键");
            assertNotNull(repositoryMapper.selectById(repository.getId()),
                    "应能从数据库查询到已保存的仓库");
            assertFalse(repository.getFullName().isBlank(), "仓库完整名称不应为空");
            assertNotNull(repository.getReadme(), "仓库 README 字段不应为空");
        }
    }
}
