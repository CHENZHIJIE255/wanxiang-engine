package com.wanxiang.engine.ai;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TokenCounterTest {

    @Test
    void countsEnglishChineseAndEmptyInput() {
        assertEquals(0, TokenCounter.count(null));
        assertEquals(0, TokenCounter.count(""));
        int en = TokenCounter.count("hello world");
        int zh = TokenCounter.count("你好，世界");
        assertTrue(en > 0, "en=" + en);
        assertTrue(zh > 0, "zh=" + zh);
        assertTrue(TokenCounter.count("hello world ".repeat(20)) > en);
    }
}
