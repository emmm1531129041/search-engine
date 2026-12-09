package com.searchengine.web;

import com.searchengine.index.IndexService;
import com.searchengine.index.SearchDiagnostics;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 本地检索评测接口测试。
 */
class SearchEvaluationControllerTests {

    @Test
    void shouldReturnCandidateListsFromIndexService() {
        IndexService indexService = mock(IndexService.class);
        SearchEvaluationController controller = new SearchEvaluationController(indexService);
        SearchDiagnostics diagnostics = new SearchDiagnostics(
                List.of(1L, 2L),
                List.of(2L, 3L),
                List.of(2L, 1L, 3L),
                "corpus-v1",
                "corpus-v1",
                true,
                true,
                100);
        when(indexService.inspectCandidates("Redis 缓存")).thenReturn(diagnostics);

        assertEquals(diagnostics, controller.candidates("Redis 缓存"));
        verify(indexService).inspectCandidates("Redis 缓存");
    }

    @Test
    void shouldRejectBlankOrOversizedQueries() {
        SearchEvaluationController controller =
                new SearchEvaluationController(mock(IndexService.class));

        assertThrows(ResponseStatusException.class, () -> controller.candidates(" "));
        assertThrows(ResponseStatusException.class, () -> controller.candidates("x".repeat(513)));
    }
}
