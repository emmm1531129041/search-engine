package com.searchengine.index;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 停用词加载与判断测试。
 */
class StopwordServiceTests {

    /**
     * 验证中英文停用词能够加载，业务关键词不会被误过滤。
     */
    @Test
    void shouldLoadChineseAndEnglishStopwords() {
        StopwordService stopwordService = new StopwordService();

        assertTrue(stopwordService.size() > 50);
        assertTrue(stopwordService.isStopword("的"));
        assertTrue(stopwordService.isStopword("the"));
        assertFalse(stopwordService.isStopword("搜索引擎"));
    }
}
