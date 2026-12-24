package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wanxiang.engine.ai.LlmRuntimeConfig;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.LlmGateway;
import com.wanxiang.engine.service.character.CharacterAgentService;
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

import java.util.Map;

/** 回合记录与审校阶段：记录员 deltas 合并、双组审校（必需组缺失/未通过即阻断）、补丁白名单与重写后始终二次复审。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TurnReviewStageService {

    public record Result(JsonNode facts, JsonNode deltas, String narration, JsonNode optionsNode) {}

    private record Patched(JsonNode facts, JsonNode deltas) {}

    private final ScenarioPromptService scenarioPromptService;
    private final ContextBuilder contextBuilder;
    private final CharacterGoalService characterGoalService;
    private final SecretClaimService secretClaimService;
    private final ContextBudgetService contextBudgetService;
    private final LlmRuntimeConfig llmRuntimeConfig;
    private final LlmGateway llm;
    private final ObjectMapper om;
    private final ReviewOrchestrator reviewOrchestrator;
    private final FactValidator factValidator;
    private final CharacterAgentService characterAgentService;
    private final TurnNarrativeStageService narrativeStage;
    private final ActorReader actorReader;

    /** 调用状态记录员并合并事实层 deltas、角色 Agent 记忆与审计信息。 */
    public JsonNode recordAndMerge(SaveState st, String input, String narration,
                                   TurnFactStageService.Result fact, TurnCharacterStageService.Result characters) {
        JsonNode recDeltas = callRecorder(st, narration, input);
        return mergeDeltasWithAgents(recDeltas, fact.factOut().path("deltas"), characters.agentStage());
    }

    /**
     * 审校并应用白名单 patch；审校未通过时让叙事层重写。
     * 重写后始终重新记录状态并执行第二轮双组审校；任一必需审校组缺失/格式错误、重写失败或二次审校未通过都会抛出异常阻断本回合落库（fail-closed）。
     */
    public Result reviewAndPatch(SaveState st, String input, TurnFactStageService.Result fact,
                                 TurnCharacterStageService.Result characters,
                                 TurnNarrativeStageService.Draft narrative, JsonNode initialDeltas) {
        JsonNode facts = characters.facts();
        JsonNode deltas = initialDeltas;
        String narration = narrative.narration();
        JsonNode optionsNode = narrative.optionsNode();
        TurnNarrativeStageService.Draft currentNarrative = narrative;

        // 审校层：对照事实清单与规则复核叙事；不过则让叙事层重写，并重新记录/二次审校。
        // 审校员可以输出 deltas_patch / facts_patch 纠正状态与感知元数据（白名单字段，pass=true 时也可带 patch）。
        JsonNode review = reviewOrchestrator.review(st, input, narration, optionsNode, deltas, facts);
        if (review == null) {
            throw new IllegalStateException("Review stage failed to produce a valid result");
        }
        Patched patched = applyReviewPatches(st, facts, deltas, review);
        facts = patched.facts();
        deltas = patched.deltas();
        if (!review.path("pass").asBoolean(true)) {
            log.info(PromptLabels.get("turn_pipeline.035"), redactForLog(review.toString()));
            String detail = reviewDetail(review);
            TurnNarrativeStageService.Draft rewritten = narrativeStage.rewriteAfterReview(st, narrative, detail);
            if (rewritten == null) {
                throw new IllegalStateException("Narrative rewrite after review failed validation");
            }
            narration = rewritten.narration();
            optionsNode = rewritten.optionsNode();
            // 严格模式：重写后重新记录状态并执行第二次双组审校；任何空结果/未通过都阻断本回合落库
            JsonNode rec2 = callRecorder(st, narration, input);
            deltas = mergeDeltasWithAgents(rec2, fact.factOut().path("deltas"), characters.agentStage());
            // 记录员重新提取会覆盖 deltas，需要把审校员第一次给出的 patch 重新盖回去
            Patched p1 = applyReviewPatches(st, facts, deltas, review);
            facts = p1.facts();
            deltas = p1.deltas();
            JsonNode review2 = reviewOrchestrator.review(st, input, narration, optionsNode, deltas, facts);
            if (review2 == null) {
                throw new IllegalStateException("Review stage failed after narrative rewrite");
            }
            Patched p2 = applyReviewPatches(st, facts, deltas, review2);
            facts = p2.facts();
            deltas = p2.deltas();
            if (!review2.path("pass").asBoolean(true)) {
                log.warn(PromptLabels.get("turn_pipeline.037"), redactForLog(review2.toString()));
                throw new IllegalStateException("Narrative failed second review: " + reviewDetail(review2).trim());
            }
            log.info(PromptLabels.get("turn_pipeline.038"));
        }
        return new Result(facts, deltas, narration, optionsNode);
    }

    private JsonNode callRecorder(SaveState st, String narration, String input) {
        try {
            String stateSystem = scenarioPromptService.append("state",
                    scenarioPromptService.loadPrompt("state.txt"), protagonistName(st));
            String stateInput = contextBuilder.buildStateInput(st, narration, input);
            String goalCtx = characterGoalService.contextBlock(st);
            if (!goalCtx.isBlank()) stateInput = stateInput + "\n" + goalCtx;
            String claimCtx = secretClaimService.contextBlock(st);
            if (!claimCtx.isBlank()) stateInput = stateInput + "\n" + claimCtx;
            for (int attempt = 0; attempt < 2; attempt++) {
                String stage = attempt == 0 ? "recorder" : "recorder_retry";
                String recAsk = contextBudgetService.fit("recorder", stateSystem,
                        attempt == 0 ? stateInput : stateInput + PromptLabels.get("turn_pipeline.061"),
                        llmRuntimeConfig.current().getRecorderMaxTokens());
                String sRaw = llm.chat(st, stage, stateSystem, recAsk);
                try {
                    JsonNode parsed = om.readTree(sRaw);
                    if (parsed.isObject()) return parsed;
                } catch (Exception ignored) {
                    // 记录员输出非 JSON 时重试一次
                }
            }
        } catch (Exception e) {
            log.warn(PromptLabels.get("turn_pipeline.062"), e.getMessage());
        }
        return null;
    }

    /** 应用审校员的 deltas_patch / facts_patch；只接受允许字段，并在 facts_patch 后重新规范化 visible/perceived_by */
    private Patched applyReviewPatches(SaveState st, JsonNode facts, JsonNode deltas, JsonNode review) {
        if (review == null || !review.isObject()) return new Patched(facts, deltas);
        JsonNode newFacts = facts;
        JsonNode factsPatch = review.path("facts_patch");
        if (factsPatch.isArray() && !factsPatch.isEmpty() && facts != null && facts.isArray()) {
            ArrayNode copy = ((ArrayNode) facts).deepCopy();
            boolean changed = false;
            for (JsonNode p : factsPatch) {
                if (!p.isObject()) continue;
                int idx = p.path("index").asInt(-1);
                if (idx < 0 || idx >= copy.size() || !copy.get(idx).isObject()) continue;
                ObjectNode f = (ObjectNode) copy.get(idx);
                if (p.has("visible")) f.put("visible", p.path("visible").asText(""));
                if (p.has("player_sees")) f.put("player_sees", p.path("player_sees").asText(""));
                if (p.path("perceived_by").isArray()) f.set("perceived_by", p.path("perceived_by").deepCopy());
                if (p.has("name") && !p.path("name").asText("").isBlank()) f.put("name", p.path("name").asText());
                changed = true;
            }
            if (changed) {
                factValidator.normalizePerceptionForFacts(copy, st.getPlayerId());
                newFacts = copy;
                log.info(PromptLabels.get("turn_pipeline.042"), factsPatch.size());
            }
        }
        JsonNode newDeltas = deltas;
        JsonNode deltasPatch = review.path("deltas_patch");
        if (deltasPatch.isObject() && !deltasPatch.isEmpty()) {
            newDeltas = TurnDeltas.applyReviewerPatch(om, deltas, deltasPatch);
            log.info(PromptLabels.get("turn_pipeline.043"), deltasPatch.fieldNames().hasNext() ? deltasPatch : "{}");
        }
        return new Patched(newFacts, newDeltas);
    }

    /** 合并记录员/事实层 deltas，并把角色 Agent 的主观记忆与审校审计信息带上（applyTurn 只消费已知字段） */
    private JsonNode mergeDeltasWithAgents(JsonNode recDeltas, JsonNode factDeltas, CharacterAgentService.AgentStageResult stage) {
        JsonNode merged = TurnDeltas.merge(om, recDeltas, factDeltas);
        ObjectNode d = merged != null && merged.isObject()
                ? (ObjectNode) merged : om.createObjectNode();
        if (stage != null && !stage.memoryNotes().isEmpty()) {
            ObjectNode mem = d.path("memory_notes").isObject()
                    ? ((ObjectNode) d.get("memory_notes")).deepCopy() : om.createObjectNode();
            stage.memoryNotes().forEach((k, v) -> mem.set(k, om.valueToTree(v)));
            d.set("memory_notes", mem);
        }
        if (stage != null && !stage.contributions().isEmpty()) {
            d.set("_agent_audit", characterAgentService.auditJson(stage.contributions()));
        }
        return d;
    }

    private String reviewDetail(JsonNode review) {
        StringBuilder sb = new StringBuilder();
        for (JsonNode v : review.path("violations")) {
            sb.append("- [").append(v.path("rule").asText("")).append("] ")
              .append(v.path("reason").asText("")).append(PromptLabels.get("turn_pipeline.065")).append(v.path("quote").asText("")).append(PromptLabels.get("turn_pipeline.066"));
        }
        String hint = review.path("fix_hint").asText("");
        if (!hint.isBlank()) sb.append(PromptLabels.get("turn_pipeline.067")).append(hint).append("\n");
        return sb.toString();
    }

    private String protagonistName(SaveState st) {
        if (st == null || st.getPlayerId() == null) return "";
        return actorReader.find(st.getPlayerId()).map(ActorView::name).orElse("");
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
