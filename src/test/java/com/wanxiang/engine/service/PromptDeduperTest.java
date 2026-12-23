package com.wanxiang.engine.service;

import com.wanxiang.engine.service.prompt.PromptDeduper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PromptDeduperTest {

    private final PromptDeduper deduper = new PromptDeduper(true);

    @Test
    void removesExactDuplicateLongLinesButKeepsStructureAndJson() {
        String duplicateRule = "- 规则：这是一条足够长的重复规则说明，必须只保留第一次出现。";
        String json = "{\"facts\":[{\"actor\":\"c_xxx\"}]}";
        String input = "【规则】\n"
                + duplicateRule + "\n"
                + duplicateRule + "\n"
                + "【第二段】\n"
                + duplicateRule + "\n"
                + "- 短行\n"
                + "- 短行\n"
                + "```json\n"
                + json + "\n"
                + json + "\n"
                + "```\n";
        String out = deduper.dedupe(input);
        assertEquals(1, count(out, duplicateRule));
        assertEquals(2, count(out, "- 短行"));
        assertEquals(2, count(out, json), "代码围栏内内容不去重");
        assertTrue(out.contains("【规则】"));
        assertTrue(out.contains("【第二段】"));
    }

    @Test
    void normalizesWhitespaceForDuplicateComparison() {
        String line = "- 规则：重复行 不应造成提示重复。";
        String spaced = "- 规则：重复行    不应造成提示重复。";
        String out = deduper.dedupe("【规则】\n" + line + "\n" + spaced + "\n");
        assertEquals(1, count(out, "不应造成提示重复"));
    }

    @Test
    void disabledDeduperReturnsOriginal() {
        PromptDeduper off = new PromptDeduper(false);
        String line = "- 规则：这是一条足够长的重复规则说明。";
        String input = "【规则】\n" + line + "\n" + line + "\n";
        assertEquals(input, off.dedupe(input));
    }

    private int count(String text, String needle) {
        int count = 0;
        int idx = 0;
        while ((idx = text.indexOf(needle, idx)) >= 0) { count++; idx += needle.length(); }
        return count;
    }
}
