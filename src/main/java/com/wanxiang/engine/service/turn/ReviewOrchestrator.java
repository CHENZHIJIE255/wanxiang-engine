package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wanxiang.engine.ai.LlmRuntimeConfig;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.WanxiangTaskExecutor;
import com.wanxiang.engine.service.LlmGateway;
import com.wanxiang.engine.service.SideQuestService;
import com.wanxiang.engine.service.StallGuardService;
import com.wanxiang.engine.service.character.CharacterGoalService;
import com.wanxiang.engine.service.context.ContextBudgetService;
import com.wanxiang.engine.service.context.ContextBuilder;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.scenario.ScenarioPromptService;
import com.wanxiang.engine.service.secret.SecretClaimService;
import com.wanxiang.engine.support.LogRedactor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * 审校编排：把原本的大型审校拆成两个独立、并发执行的小组：
 * - reviewer_knowledge：知识边界、泄密、角色台词越权、未证实指控与感知元数据；
 * - reviewer_narrative：叙事、可玩性、连续性、目标/支线/防卡死等规则。
 * 两个小组只拿到各自需要的上下文；结果由引擎确定性合并，patch 仍经过白名单才能应用。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReviewOrchestrator {

    private final ContextBuilder contextBuilder;
    private final ScenarioPromptService scenarioPromptService;
    private final ContextBudgetService contextBudgetService;
    private final LlmRuntimeConfig llmRuntimeConfig;
    private final LlmGateway llm;
    private final ObjectMapper om;
    private final SideQuestService sideQuestService;
    private final CharacterGoalService characterGoalService;
    private final SecretClaimService secretClaimService;
    private final StallGuardService stallGuardService;
    private final ActorReader actorReader;
    private final WanxiangTaskExecutor taskExecutor;

    /** 返回合并后的审校结果；两个必需小组都必须返回合法对象，任一缺失/非法或 pass=false 即由审校阶段阻断本回合。 */
    public JsonNode review(SaveState st, String input, String narration, JsonNode options,
                           JsonNode deltas, JsonNode facts) {
        String playerId = st == null ? null : st.getPlayerId();
        String protagonist = playerId == null ? "" : actorReader.find(playerId).map(ActorView::name).orElse(playerId);
        String sysKnowledge = scenarioPromptService.append("review",
                scenarioPromptService.loadPrompt("review_knowledge.txt"), protagonist);
        String sysNarrative = scenarioPromptService.append("review",
                scenarioPromptService.loadPrompt("review_narrative.txt"), protagonist);

        String inKnowledge = buildKnowledgeInput(st, input, narration, options, deltas, facts);
        String inNarrative = buildNarrativeInput(st, input, narration, options, deltas, facts);
        int maxTokens = llmRuntimeConfig.current().getReviewerMaxTokens();
        String askKnowledge = contextBudgetService.fit("reviewer_knowledge", sysKnowledge, inKnowledge, maxTokens);
        String askNarrative = contextBudgetService.fit("reviewer_narrative", sysNarrative, inNarrative, maxTokens);

        CompletableFuture<JsonNode> knowledgeFuture = CompletableFuture.supplyAsync(
                () -> callGroup(st, "reviewer_knowledge", sysKnowledge, askKnowledge), taskExecutor.executor());
        CompletableFuture<JsonNode> narrativeFuture = CompletableFuture.supplyAsync(
                () -> callGroup(st, "reviewer_narrative", sysNarrative, askNarrative), taskExecutor.executor());
        JsonNode knowledge = knowledgeFuture.join();
        JsonNode narrative = narrativeFuture.join();
        return mergeReviews(narrative, knowledge);
    }

    private String buildKnowledgeInput(SaveState st, String input, String narration, JsonNode options,
                                       JsonNode deltas, JsonNode facts) {
        try {
            String in = contextBuilder.buildKnowledgeReviewInput(st, narration, options, deltas, input, facts);
            String claimCtx = secretClaimService.contextBlock(st);
            if (!claimCtx.isBlank()) in = in + "\n" + claimCtx;
            return in;
        } catch (Exception e) {
            log.warn("构建知识边界审校上下文失败：{}", e.getMessage());
            return "";
        }
    }

    private String buildNarrativeInput(SaveState st, String input, String narration, JsonNode options,
                                       JsonNode deltas, JsonNode facts) {
        try {
            String in = contextBuilder.buildNarrativeReviewInput(st, narration, options, deltas, input, facts);
            String sideQuestCtx = sideQuestService.contextBlock(st);
            if (!sideQuestCtx.isBlank()) in = in + "\n" + sideQuestCtx;
            String goalCtx = characterGoalService.contextBlock(st);
            if (!goalCtx.isBlank()) in = in + "\n" + goalCtx;
            String antiStall = stallGuardService.reviewDirective(st);
            if (!antiStall.isBlank()) in = in + "\n" + antiStall;
            return in;
        } catch (Exception e) {
            log.warn("构建叙事审校上下文失败：{}", e.getMessage());
            return "";
        }
    }

    private JsonNode callGroup(SaveState st, String stage, String sys, String ask) {
        try {
            String raw = llm.chat(st, stage, sys, ask);
            JsonNode r = om.readTree(raw);
            if (r != null && r.isObject() && r.has("pass")) return r;
            String snippet = raw == null ? "" : raw.substring(0, Math.min(200, raw.length()));
            log.warn(PromptLabels.get("turn_pipeline.063"), raw == null ? 0 : raw.length(), redactForLog(snippet));
        } catch (Exception e) {
            log.warn(PromptLabels.get("turn_pipeline.064"), e.getMessage());
        }
        return null;
    }

    /** 按固定顺序合并两组审校结果（叙事组在前、知识组在后），与并发完成顺序无关；任一必需组缺失即 fail-closed。 */
    public JsonNode mergeReviews(JsonNode narrative, JsonNode knowledge) {
        if (narrative == null || !narrative.isObject() || knowledge == null || !knowledge.isObject()) return null;
        ObjectNode merged = om.createObjectNode();
        boolean pass = true;
        ArrayNode violations = om.createArrayNode();
        List<String> hints = new ArrayList<>();
        ObjectNode deltaPatch = om.createObjectNode();
        ArrayNode factsPatch = om.createArrayNode();
        List<JsonNode> groups = new ArrayList<>();
        groups.add(narrative);
        groups.add(knowledge);
        for (JsonNode r : groups) {
            if (!r.path("pass").asBoolean(true)) pass = false;
            if (r.path("violations").isArray()) {
                for (JsonNode v : r.path("violations")) violations.add(v.deepCopy());
            }
            String hint = r.path("fix_hint").asText("");
            if (!hint.isBlank() && !hints.contains(hint)) hints.add(hint);
            if (r.path("deltas_patch").isObject()) {
                deltaPatch = TurnDeltas.applyReviewerPatch(om, deltaPatch, r.path("deltas_patch"));
            }
            if (r.path("facts_patch").isArray()) {
                for (JsonNode p : r.path("facts_patch")) factsPatch.add(p.deepCopy());
            }
        }
        merged.put("pass", pass);
        if (!violations.isEmpty()) merged.set("violations", violations);
        if (!hints.isEmpty()) merged.put("fix_hint", String.join("；", hints));
        if (!deltaPatch.isEmpty()) merged.set("deltas_patch", deltaPatch);
        if (!factsPatch.isEmpty()) merged.set("facts_patch", factsPatch);
        return merged;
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
