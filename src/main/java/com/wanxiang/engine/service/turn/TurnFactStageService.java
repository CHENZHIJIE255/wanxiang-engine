package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wanxiang.engine.ai.LlmRuntimeConfig;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.ActorLocationService;
import com.wanxiang.engine.service.GameToolService;
import com.wanxiang.engine.service.WanxiangTaskExecutor;
import com.wanxiang.engine.service.LlmGateway;
import com.wanxiang.engine.service.MemoryPrefetchService;
import com.wanxiang.engine.service.NpcStatusService;
import com.wanxiang.engine.service.SideQuestService;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.support.LogRedactor;
import com.wanxiang.engine.service.StallGuardService;
import com.wanxiang.engine.service.character.CharacterGoalService;
import com.wanxiang.engine.service.context.ContextBudgetService;
import com.wanxiang.engine.service.context.ContextBuilder;
import com.wanxiang.engine.service.knowledge.KnowledgeBase;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.scenario.ScenarioPromptService;
import com.wanxiang.engine.service.secret.SecretClaimService;
import com.wanxiang.engine.service.secret.SecretExposureService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** 回合事实阶段：GM 多轮 want/tools、记忆预取、FactValidator 校验与玩家秘密暴露/指控检测。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TurnFactStageService {

    public record Result(String context, List<String> lookups, JsonNode factOut,
                         MemoryPrefetchService.PrefetchPlan prefetchPlan,
                         List<Map<String, Object>> secretExposures,
                         List<Map<String, Object>> secretClaims,
                         String antiStall) {}

    private final ScenarioPromptService scenarioPromptService;
    private final ContextBuilder contextBuilder;
    private final ActorLocationService actorLocationService;
    private final SideQuestService sideQuestService;
    private final CharacterGoalService characterGoalService;
    private final SecretClaimService secretClaimService;
    private final StallGuardService stallGuardService;
    private final NpcStatusService npcStatusService;
    private final MemoryPrefetchService memoryPrefetchService;
    private final WanxiangTaskExecutor taskExecutor;
    private final ContextBudgetService contextBudgetService;
    private final LlmRuntimeConfig llmRuntimeConfig;
    private final LlmGateway llm;
    private final KnowledgeBase knowledgeBase;
    private final FactValidator factValidator;
    private final GameToolService gameToolService;
    private final SecretExposureService secretExposureService;
    private final ActorReader actorReader;
    private final ObjectMapper om;

    public Result run(SaveState st, String input) throws Exception {
        // ===== 事实层 GM：输出带角色 id 的 facts + deltas（不写渲染文字）=====
        npcStatusService.sanitizeNpcStatus(st);

        String factsSystem = scenarioPromptService.append("facts",
                scenarioPromptService.loadPrompt("facts.txt"), protagonistName(st));
        String context = contextBuilder.build(st, input);
        String actorLocations = actorLocationService.contextBlock(st);
        if (!actorLocations.isBlank()) context = context + "\n" + actorLocations + "\n";
        String sideQuestCtx = sideQuestService.contextBlock(st);
        if (!sideQuestCtx.isBlank()) context = context + "\n" + sideQuestCtx + "\n";
        String goalCtx = characterGoalService.contextBlock(st);
        if (!goalCtx.isBlank()) context = context + "\n" + goalCtx + "\n";
        String claimCtx = secretClaimService.contextBlock(st);
        if (!claimCtx.isBlank()) context = context + "\n" + claimCtx + "\n";
        String antiStall = stallGuardService.directive(st);
        if (!antiStall.isBlank()) context = context + "\n" + antiStall + "\n";
        SaveStateData data = SaveStateData.of(st);
        data.clearTurnNotices();
        data.clearGoalNotices();

        // 事实层 LLM 调用期间并行预取候选角色的轻量记忆切片；失败/超时自动退回按需查询
        CompletableFuture<MemoryPrefetchService.PrefetchPlan> prefetchFuture =
                CompletableFuture.supplyAsync(() -> {
                    try {
                        return memoryPrefetchService.prefetch(st, input);
                    } catch (Exception e) {
                        log.warn("记忆预取失败（将按需查询）：{}", e.getMessage());
                        return null;
                    }
                }, taskExecutor.executor());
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
                log.warn(PromptLabels.get("turn_pipeline.004"), lastFactRaw.length(), redactForLog(snippet(lastFactRaw)));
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
                    log.info(PromptLabels.get("turn_pipeline.010"), id, doc != null ? PromptLabels.get("turn_pipeline.011") + doc.length() + PromptLabels.get("turn_pipeline.012") : PromptLabels.get("turn_pipeline.013"));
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
            log.warn(PromptLabels.get("turn_pipeline.020"), lastFactRaw.length(), redactForLog(snippet(lastFactRaw)));
            factAsk = factAsk + PromptLabels.get("turn_pipeline.021");
        }
        if (factOut == null) {
            throw new IllegalStateException("Fact layer output could not be parsed: " + String.join(PromptLabels.get("turn_pipeline.022"), errs)
                    + (lastFactRaw.isBlank() ? "" : PromptLabels.get("turn_pipeline.023") + redactForLog(snippet(lastFactRaw))));
        }
        MemoryPrefetchService.PrefetchPlan prefetchPlan = awaitPrefetch(prefetchFuture);
        JsonNode baseFacts = factOut.path("facts");

        // 主角公开说出秘密：提前生成本回合“当前秘密暴露”台账，并并入过滤器授权
        List<Map<String, Object>> secretExposures = secretExposureService.detectPlayerExposures(st, input, baseFacts, factOut);
        if (!secretExposures.isEmpty()) {
            secretExposureService.mergeExposuresInMemory(st, secretExposures);
            log.info(PromptLabels.get("turn_pipeline.024"), secretExposures.size());
        }
        // 玩家未授权说出的秘密关键词：只记为 unverified claim（不授予任何角色秘密知识）
        List<Map<String, Object>> secretClaims = secretClaimService.detectPlayerClaims(st, input, baseFacts, factOut);
        if (!secretClaims.isEmpty()) {
            secretClaimService.mergeClaimsInMemory(st, secretClaims);
            log.info(PromptLabels.get("turn_pipeline.025"), secretClaims.size());
        }
        return new Result(context, lookups, factOut, prefetchPlan, secretExposures, secretClaims, antiStall);
    }

    private MemoryPrefetchService.PrefetchPlan awaitPrefetch(
            CompletableFuture<MemoryPrefetchService.PrefetchPlan> future) {
        try {
            return future.get(2, TimeUnit.SECONDS);
        } catch (Exception e) {
            log.warn("记忆预取未在等待时间内完成，改用按需查询：{}", e.getMessage());
            future.cancel(true);
            return null;
        }
    }

    private String protagonistName(SaveState st) {
        if (st == null || st.getPlayerId() == null) return "";
        return actorReader.find(st.getPlayerId()).map(ActorView::name).orElse("");
    }

    private static String snippet(String raw) {
        if (raw == null) return "";
        String t = raw.replace('\n', ' ').replace('\r', ' ').trim();
        return t.length() > 180 ? t.substring(0, 180) + PromptLabels.get("turn_pipeline.014") : t;
    }

    private String redactForLog(String text) {
        String key = null;
        try {
            LlmRuntimeConfig.Settings settings = llmRuntimeConfig == null ? null : llmRuntimeConfig.current();
            key = settings == null ? null : settings.getApiKey();
        } catch (Exception ignored) {
            // best-effort：取不到 API key 时仍使用通用脱敏规则
        }
        return LogRedactor.redact(text, key);
    }

}
