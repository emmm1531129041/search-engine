package com.searchengine.web;

import com.searchengine.index.IndexService;
import com.searchengine.repository.entity.RepositoryEntity;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 代码仓库搜索 HTTP 接口测试。
 */
@WebMvcTest(SearchController.class)
class SearchControllerTests {

    /** MVC 测试客户端。 */
    @Autowired
    private MockMvc mockMvc;

    /** 仓库索引搜索服务。 */
    @MockBean
    private IndexService indexService;

    /**
     * 验证 GET /search 的参数传递和 JSON 响应格式。
     *
     * @throws Exception HTTP 接口调用失败
     */
    @Test
    void shouldSearchRepositoriesByQuery() throws Exception {
        RepositoryEntity repository = new RepositoryEntity();
        repository.setId(10_210_296L);
        repository.setFullName("gou-xinjies/data-structure");
        repository.setHtmlUrl("https://gitee.com/gou-xinjies/data-structure.git");
        repository.setReadme("# java数据结构\r\n");
        repository.setRepositoryId(37_305_308L);
        when(indexService.search("数据结构")).thenReturn(List.of(repository));

        mockMvc.perform(get("/search").param("query", "数据结构"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(10_210_296L))
                .andExpect(jsonPath("$[0].fullName").value("gou-xinjies/data-structure"))
                .andExpect(jsonPath("$[0].htmlUrl")
                        .value("https://gitee.com/gou-xinjies/data-structure.git"))
                .andExpect(jsonPath("$[0].readmeSnippet").value("# java数据结构"))
                .andExpect(jsonPath("$[0].readme").doesNotExist())
                .andExpect(jsonPath("$[0].repositoryId").value(37_305_308L));

        verify(indexService).search("数据结构");
    }
}
