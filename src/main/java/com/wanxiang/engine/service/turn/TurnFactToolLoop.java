package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wanxiang.engine.ai.LlmRuntimeConfig;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.GameToolService;
import com.wanxiang.engine.service.LlmGateway;
import com.wanxiang.engine.service.context.ContextBudgetService;
import com.wanxiang.engine.service.knowledge.KnowledgeBase;
import com.wanxiang.engine.service.prompt.PromptLabels;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import java.util.ArrayList;
import java.util.List;

/** 事实层 GM 工具循环：最多 6 轮 LLM，处理 want 资料查询、只读工具调用、事实校验与纠错重试。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TurnFactToolLoop {

    public record Result(JsonNode factOut, List<String> lookups) {}

    private final ContextBudgetService contextBudgetService;
    private final LlmRuntimeConfig llmRuntimeConfig;
    private final LlmGateway llm;
    private final KnowledgeBase knowledgeBase;
    private final FactValidator factValidator;
    private final GameToolService gameToolService;
    private final ObjectMapper om;

    public Result run(SaveState st, String factsSystem, String context) {
        JsonNode factOut = null;
        List<String> errs = new ArrayList<>();
        List<String> lookups = new ArrayList<>();
        String factAsk = context;
        String lastFactRaw = "";
        int toolCalls = 0;
        final int maxFactRounds = 6;
        for (int round = 0; round < maxFactRounds && factOut == null; round++) {
            String budgetedFactAsk = contextBudgetService.fit("facts", factsSystem, factAsk,
                    llmRuntimeConfig.current().getFactsMaxTokens());
            String raw = llm.chat(st, "facts", factsSystem, budgetedFactAsk);
            lastFactRaw = raw == null ? "" : raw;
            JsonNode jf;
            try {
                jf = om.readTree(lastFactRaw);
            } catch (Exception e) {
                errs = List.of(PromptLabels.get("turn_pipeline.003"));
                log.warn(PromptLabels.get("turn_pipeline.004"), lastFactRaw.length(),
                        TurnSupport.redactForLog(snippet(lastFactRaw), llmRuntimeConfig));
                factAsk = factAsk + PromptLabels.get("turn_pipeline.005");
                continue;
            }
            if (jf != null && jf.isArray()) {
                ObjectNode wrap = om.createObjectNode();
                wrap.set("facts", jf);
                wrap.set("deltas", om.createObjectNode());
                jf = wrap;
            }
            // 优先接受已经带 facts 的输出（避免同时出现 want 时浪费一轮）
            if (jf != null && jf.isObject() && jf.path("facts").isArray()) {
                String fp = factValidator.validateAndNormalizeFacts(jf.path("facts"), jf.path("deltas"), st.getPlayerId());
                if (fp == null) {
                    factOut = jf;
                    break;
                }
                errs = List.of(fp);
                log.warn(PromptLabels.get("turn_pipeline.006"), fp);
                factAsk = factAsk + PromptLabels.get("turn_pipeline.007") + fp;
                continue;
            }
            // 工具：GM 用 want 查资料（整回合最多查 2 份；查完后模型再要资料则明确要求直接输出最终 JSON）
            if (jf != null && jf.isObject() && jf.path("want").isArray() && !jf.path("want").isEmpty()) {
                if (lookups.size() >= 2) {
                    factAsk = factAsk + PromptLabels.get("turn_pipeline.008");
                    continue;
                }
                StringBuilder extra = new StringBuilder();
                for (JsonNode wn : jf.path("want")) {
                    if (lookups.size() >= 2) break;
                    String id = wn.asText("").trim();
                    String doc = knowledgeBase.docContent(id);
                    lookups.add(id + (doc != null ? "" : PromptLabels.get("turn_pipeline.009")));
                    log.info(PromptLabels.get("turn_pipeline.010"), id,
                            doc != null
                                    ? PromptLabels.get("turn_pipeline.011") + doc.length() + PromptLabels.get("turn_pipeline.012")
                                    : PromptLabels.get("turn_pipeline.013"));
                    if (doc != null) {
                        String t = doc.length() > 1200 ? doc.substring(0, 1200) + PromptLabels.get("turn_pipeline.014") : doc;
                        extra.append(PromptLabels.get("turn_pipeline.015")).append(id).append(PromptLabels.get("turn_pipeline.016")).append(t).append("\n");
                    } else {
                        extra.append(PromptLabels.get("turn_pipeline.015")).append(id).append(PromptLabels.get("turn_pipeline.017"));
                    }
                }
                factAsk = factAsk + extra + PromptLabels.get("turn_pipeline.018");
                continue;
            }
            // 工具：GM 可按需查询历史事件/记忆/提议（只读；每回合最多 4 次）
            if (jf != null && jf.isObject() && jf.path("tools").isArray() && !jf.path("tools").isEmpty()) {
                if (toolCalls >= 4) {
                    factAsk = factAsk + PromptLabels.get("game_tool.021");
                    continue;
                }
                StringBuilder extra = new StringBuilder(PromptLabels.get("game_tool.001"));
                int executed = 0;
                for (JsonNode tn : jf.path("tools")) {
                    if (toolCalls >= 4) break;
                    String toolName = tn.path("name").asText("").trim();
                    JsonNode toolArgs = tn.has("args") && tn.get("args").isObject() ? tn.get("args") : om.createObjectNode();
                    String toolResult = gameToolService.execute(st, toolName, toolArgs);
                    toolCalls++;
                    executed++;
                    log.info("事实层 GM 工具调用：{} {} -> {} 字符", toolName, toolArgs, toolResult.length());
                    extra.append(PromptLabels.get("game_tool.002")).append(toolName)
                            .append(PromptLabels.get("game_tool.003")).append(toolArgs.toString())
                            .append(PromptLabels.get("game_tool.004")).append(toolResult).append("\n");
                }
                if (executed > 0) {
                    factAsk = factAsk + extra + PromptLabels.get("turn_pipeline.018");
                    continue;
                }
            }
            errs = List.of(PromptLabels.get("turn_pipeline.019"));
            log.warn(PromptLabels.get("turn_pipeline.020"), lastFactRaw.length(),
                    TurnSupport.redactForLog(snippet(lastFactRaw), llmRuntimeConfig));
            factAsk = factAsk + PromptLabels.get("turn_pipeline.021");
        }
        if (factOut == null) {
            throw new IllegalStateException("Fact layer output could not be parsed: " + String.join(PromptLabels.get("turn_pipeline.022"), errs)
                    + (lastFactRaw.isBlank() ? "" : PromptLabels.get("turn_pipeline.023")
                    + TurnSupport.redactForLog(snippet(lastFactRaw), llmRuntimeConfig)));
        }
        return new Result(factOut, lookups);
    }

    private static String snippet(String raw) {
        if (raw == null) return "";
        String t = raw.replace('\n', ' ').replace('\r', ' ').trim();
        return t.length() > 180 ? t.substring(0, 180) + PromptLabels.get("turn_pipeline.014") : t;
    }
}
