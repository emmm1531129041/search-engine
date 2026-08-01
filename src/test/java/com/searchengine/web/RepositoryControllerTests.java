package com.searchengine.web;

import com.searchengine.repository.entity.RepositoryEntity;
import com.searchengine.repository.service.RepositoryDetailService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 仓库详情 HTTP 接口测试。
 */
@WebMvcTest(RepositoryController.class)
class RepositoryControllerTests {

    /** MVC 测试客户端。 */
    @Autowired
    private MockMvc mockMvc;

    /** 仓库详情查询服务。 */
    @MockBean
    private RepositoryDetailService repositoryDetailService;

    /**
     * 验证详情接口返回完整 README。
     *
     * @throws Exception HTTP 接口调用失败
     */
    @Test
    void shouldReturnRepositoryWithFullReadme() throws Exception {
        RepositoryEntity repository = new RepositoryEntity();
        repository.setId(10_210_296L);
        repository.setFullName("gou-xinjies/data-structure");
        repository.setHtmlUrl("https://gitee.com/gou-xinjies/data-structure.git");
        repository.setReadme("# java数据结构\r\n完整 README 内容");
        repository.setRepositoryId(37_305_308L);
        when(repositoryDetailService.findById(10_210_296L)).thenReturn(Optional.of(repository));

        mockMvc.perform(get("/repositories/10210296"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(10_210_296L))
                .andExpect(jsonPath("$.readme").value("# java数据结构\r\n完整 README 内容"));
    }

    /**
     * 验证仓库不存在时返回 404。
     *
     * @throws Exception HTTP 接口调用失败
     */
    @Test
    void shouldReturnNotFoundForUnknownRepository() throws Exception {
        when(repositoryDetailService.findById(999L)).thenReturn(Optional.empty());

        mockMvc.perform(get("/repositories/999"))
                .andExpect(status().isNotFound());
    }
}
