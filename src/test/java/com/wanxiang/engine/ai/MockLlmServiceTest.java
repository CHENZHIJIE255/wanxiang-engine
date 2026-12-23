package com.wanxiang.engine.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MockLlmServiceTest {

    private final MockLlmService svc = new MockLlmService(new ObjectMapper());

    @Test
    void reviewerPromptContainingRoleAgentMentionStillReturnsReviewPass() throws Exception {
        // 审校系统提示 R15 含“角色 Agent”字样，不能被误判为角色 Agent 分支
        String reviewPrompt = "你是时间线跑团的审校员。\nR15 角色 Agent 输出只能由对应角色在允许范围内说出。";
        String out = svc.chat(reviewPrompt, "审查内容");
        assertTrue(new ObjectMapper().readTree(out).path("pass").asBoolean(false), "审校阶段应返回 pass=true，实际：" + out);
    }

    @Test
    void roleAgentPromptStillReturnsActorResponse() throws Exception {
        String out = svc.chat("你是本次跑团中的角色 Agent：只扮演【你是谁】这一名角色。", "角色输入");
        assertTrue(new ObjectMapper().readTree(out).has("actor"));
        assertTrue(new ObjectMapper().readTree(out).has("speech"));
    }

    @Test
    void recorderAndSummarizeRoutesWork() throws Exception {
        assertEquals("+10m", new ObjectMapper().readTree(svc.chat("你是状态记录员。", "记录")).path("time").asText());
        assertTrue(new ObjectMapper().readTree(svc.chat("请生成摘要", "前情")).has("summary"));
    }
}
