package com.wanxiang.engine.service;

import com.wanxiang.engine.ai.LlmResult;
import com.wanxiang.engine.ai.LlmService;
import lombok.extern.slf4j.Slf4j;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.prompt.PromptAuditService;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.prompt.PromptDeduper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;


/**
 * 统一的 LLM 调用入口（Decorator/Facade）：负责调用模型并把完整 prompt/响应交给 PromptAuditService 审计。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LlmGateway {

    private final LlmService llm;
    private final PromptAuditService promptAudit;
    private final PromptDeduper promptDeduper;

    public String chat(SaveState st, String stage, String systemPrompt, String userPrompt) {
        int turnNo = st == null ? 0 : SaveStateData.of(st).turnNo() + 1;
        return chat(st, turnNo, stage, systemPrompt, userPrompt);
    }

    public String chat(SaveState st, int turnNo, String stage, String systemPrompt, String userPrompt) {
        long t0 = System.nanoTime();
        String sys = promptDeduper.dedupe(systemPrompt);
        String usr = promptDeduper.dedupe(userPrompt);
        try {
            LlmResult result = llm.chatDetailed(sys, usr, stage);
            String raw = result == null ? null : result.content();
            long ms = (System.nanoTime() - t0) / 1_000_000L;
            promptAudit.record(st, turnNo, stage, sys, usr, raw, ms, null);
            log.debug("LLM 调用完成：stage={} durationMs={} promptTokens={} completionTokens={}",
                    stage, ms, result == null ? 0 : result.promptTokens(), result == null ? 0 : result.completionTokens());
            return raw;
        } catch (RuntimeException e) {
            long ms = (System.nanoTime() - t0) / 1_000_000L;
            promptAudit.record(st, turnNo, stage, sys, usr, null, ms, e.toString());
            throw e;
        }
    }

}
