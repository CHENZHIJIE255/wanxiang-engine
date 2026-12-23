package com.wanxiang.engine.service;

import com.wanxiang.engine.ai.TokenCounter;
import com.wanxiang.engine.service.context.ContextBudgetService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ContextBudgetServiceTest {

    private final ContextBudgetService service = new ContextBudgetService();

    @Test
    void leavesPromptUnchangedWithinBudgetOrWhenDisabled() {
        String sys = "system rules";
        String user = "【场景】short context";
        assertEquals(user, service.fit("facts", sys, user, 1000));
        String huge = "【场景】" + "很长内容".repeat(2000);
        assertEquals(huge, service.fit("facts", sys, huge, 0));
    }

    @Test
    void trimsLongestSectionsToBudgetAndKeepsOtherSections() {
        String sys = "system rules";
        String longSection = "【事实层清单】" + "事实内容甲乙丙丁".repeat(600);
        String user = "【时间】第1天 09:00\n【地点】站台\n" + longSection + "\n【行动】询问对方";
        int before = TokenCounter.count(sys + "\n" + user);
        assertTrue(before > 1500);
        String out = service.fit("reviewer", sys, user, 1500);
        int after = TokenCounter.count(sys + "\n" + out);
        assertTrue(after < before);
        assertTrue(out.contains("【时间】第1天 09:00"));
        assertTrue(out.contains("【地点】站台"));
        assertTrue(out.contains("【行动】询问对方"));
        assertTrue(out.contains("【事实层清单】"));
        assertTrue(out.contains("已截断"));
    }
}
