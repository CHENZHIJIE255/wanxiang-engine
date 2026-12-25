package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.ai.LlmRuntimeConfig;
import com.wanxiang.engine.domain.arc.ArcNode;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.domain.content.WorldFact;
import com.wanxiang.engine.service.store.ArcStore;
import com.wanxiang.engine.service.store.ScenarioContentStore;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.LlmGateway;
import com.wanxiang.engine.service.SideQuestService;
import com.wanxiang.engine.service.character.CharacterGoalService;
import com.wanxiang.engine.service.context.ContextBudgetService;
import com.wanxiang.engine.service.context.ContextBuilder;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.scenario.ScenarioPromptService;
import com.wanxiang.engine.service.knowledge.ObserverTextSanitizer;
import com.wanxiang.engine.service.secret.SecretClaimService;
import com.wanxiang.engine.domain.secret.SecretMatcher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 回合叙事阶段：迷雾事实投影、完整叙事生成、合法性/锁定事实校验、玩家视角脱敏与重写。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TurnNarrativeStageService {

    public record Draft(String narration, JsonNode optionsNode, String narrSystem, String narrInput) {}

    private final ScenarioPromptService scenarioPromptService;
    private final ContextBuilder contextBuilder;
    private final SideQuestService sideQuestService;
    private final CharacterGoalService characterGoalService;
    private final SecretClaimService secretClaimService;
    private final ContextBudgetService contextBudgetService;
    private final LlmRuntimeConfig llmRuntimeConfig;
    private final LlmGateway llm;
    private final Validator validator;
    private final ObserverTextSanitizer observerTextSanitizer;
    private final ActorReader actorReader;
    private final ArcStore arcStore;
    private final ScenarioContentStore contentStore;
    private final ObjectMapper om;

    public Draft generate(SaveState st, String input, TurnFactStageService.Result fact,
                          TurnCharacterStageService.Result characters) throws Exception {
        String narrSystem = scenarioPromptService.append("narrative",
                scenarioPromptService.loadPrompt("narrative.txt"),
                TurnSupport.protagonistName(st, actorReader));
        String narrInput = contextBuilder.buildNarrativeInput(st, characters.factOutForNarrative(), input);
        String sideQuestNarr = sideQuestService.narrativeBlock(st);
        if (!sideQuestNarr.isBlank()) narrInput = narrInput + "\n" + sideQuestNarr + "\n";
        String goalNarr = characterGoalService.contextBlock(st);
        if (!goalNarr.isBlank()) narrInput = narrInput + "\n" + goalNarr + "\n";
        String claimNarr = secretClaimService.contextBlock(st);
        if (!claimNarr.isBlank()) narrInput = narrInput + "\n" + claimNarr + "\n";
        if (!fact.antiStall().isBlank()) narrInput = narrInput + "\n" + fact.antiStall() + "\n";

        JsonNode j = null;
        List<String> errs = new ArrayList<>();
        for (int attempt = 0; attempt < 2; attempt++) {
            String ask = attempt == 0 ? narrInput
                    : narrInput + PromptLabels.get("turn_pipeline.027") + String.join(PromptLabels.get("turn_pipeline.022"), errs) + PromptLabels.get("turn_pipeline.028");
            // 叙事不再边生成边推给前端：完整 JSON 通过解析、叙事/锁定事实校验与审校后才一次性展示
            String narrAsk = contextBudgetService.fit("narrative", narrSystem, ask,
                    llmRuntimeConfig.current().getNarrativeMaxTokens());
            String raw = llm.chat(st, "narrative", narrSystem, narrAsk);
            try {
                j = om.readTree(raw);
            } catch (Exception e) {
                errs = List.of(PromptLabels.get("turn_pipeline.003"));
                j = null;
                continue;
            }
            errs = new ArrayList<>();
            errs.addAll(validator.checkNarration(j.path("narration").asText("")));
            errs.addAll(validator.checkOptions(j.path("options")));
            if (errs.isEmpty()) break;
        }
        if (j == null) throw new IllegalStateException("Narrative layer output could not be parsed: " + String.join("; ", errs));

        String narration = j.path("narration").asText("");
        List<String> narrErrs = validator.checkNarration(narration);
        if (!narrErrs.isEmpty()) throw new IllegalStateException("Narrative layer output failed validation: " + String.join("; ", narrErrs));
        JsonNode optionsNode = j.path("options");
        if (!validator.checkOptions(optionsNode).isEmpty()) {
            ArcNode cur = currentNode(st);
            if (cur != null && cur.getRaw() != null) optionsNode = om.readTree(cur.getRaw());
            else optionsNode = om.createArrayNode();
        }

        // 硬性检查：未解锁事实关键词不得出现在叙事或选项里（归一化匹配，防空格/全角绕过）；命中则重写一次
        String hardMsg = lockedFactViolation(st, narration, optionsNode);
        if (!hardMsg.isEmpty()) {
            log.info(PromptLabels.get("turn_pipeline.030"), hardMsg);
            String failure = null;
            try {
                JsonNode jh = om.readTree(llm.chat(st, "narrative_hard_rewrite", narrSystem,
                        narrInput + PromptLabels.get("turn_pipeline.031") + hardMsg));
                String nh = jh.path("narration").asText("");
                JsonNode candidateOptions = validator.checkOptions(jh.path("options")).isEmpty()
                        ? jh.path("options") : optionsNode;
                if (!nh.isBlank() && validator.checkNarration(nh).isEmpty()
                        && lockedFactViolation(st, nh, candidateOptions).isEmpty()) {
                    narration = nh;
                    optionsNode = candidateOptions;
                    log.info(PromptLabels.get("turn_pipeline.032"));
                } else {
                    failure = PromptLabels.get("turn_pipeline.033");
                    log.warn(failure);
                }
            } catch (Exception e) {
                log.warn(PromptLabels.get("turn_pipeline.034"), e.getMessage());
                failure = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            }
            if (failure != null) {
                throw new IllegalStateException("Narrative failed locked fact check after rewrite: " + failure);
            }
        }
        Sanitized finalOut = sanitizeForPlayer(st, narration, optionsNode);
        return new Draft(finalOut.narration(), finalOut.options(), narrSystem, narrInput);
    }

    /** 审校未通过后按 fix_hint 重写叙事与选项；重写无效时返回 null，调用方保留原叙事。 */
    public Draft rewriteAfterReview(SaveState st, Draft draft, String reviewDetail) {
        try {
            String rewriteAsk = contextBudgetService.fit("narrative_review_rewrite", draft.narrSystem(),
                    draft.narrInput() + PromptLabels.get("turn_pipeline.036") + reviewDetail,
                    llmRuntimeConfig.current().getNarrativeMaxTokens());
            JsonNode j2 = om.readTree(llm.chat(st, "narrative_review_rewrite", draft.narrSystem(), rewriteAsk));
            String n2 = j2.path("narration").asText("");
            JsonNode optionsNode = j2.path("options");
            if (!validator.checkOptions(optionsNode).isEmpty()) {
                ArcNode cur = currentNode(st);
                if (cur != null && cur.getRaw() != null) optionsNode = om.readTree(cur.getRaw());
                else optionsNode = om.createArrayNode();
            }
            if (n2.isBlank() || !validator.checkNarration(n2).isEmpty()
                    || !lockedFactViolation(st, n2, optionsNode).isEmpty()) {
                log.warn(PromptLabels.get("turn_pipeline.040"));
                return null;
            }
            Sanitized finalOut = sanitizeForPlayer(st, n2, optionsNode);
            return new Draft(finalOut.narration(), finalOut.options(), draft.narrSystem(), draft.narrInput());
        } catch (Exception e) {
            log.warn(PromptLabels.get("turn_pipeline.041"), e.getMessage());
            return null;
        }
    }

    private ArcNode currentNode(SaveState st) {
        SaveStateData data = SaveStateData.of(st);
        String arcId = data.activeArc();
        int ord = data.nodeOrd();
        List<ArcNode> nodes = arcStore.findNodesByArcIdOrderByOrdAsc(arcId);
        return ord < nodes.size() ? nodes.get(ord) : null;
    }

    private record Sanitized(String narration, JsonNode options) {}

    /** 最终玩家可见叙事/选项按观察者视角再脱敏一次，作为确定性兜底。 */
    private Sanitized sanitizeForPlayer(SaveState st, String narration, JsonNode optionsNode) {
        ActorView player = st == null || st.getPlayerId() == null ? null : actorReader.find(st.getPlayerId()).orElse(null);
        if (player == null) return new Sanitized(narration, optionsNode);
        String cleanNarration = observerTextSanitizer.sanitizeForObserverView(st, player, narration);
        if (optionsNode == null || !optionsNode.isArray()) return new Sanitized(cleanNarration, optionsNode);
        com.fasterxml.jackson.databind.node.ArrayNode cleanOptions = om.createArrayNode();
        for (JsonNode option : optionsNode) {
            if (option != null && option.isObject()) {
                com.fasterxml.jackson.databind.node.ObjectNode copy = (com.fasterxml.jackson.databind.node.ObjectNode) option.deepCopy();
                if (copy.path("text").isTextual()) {
                    copy.put("text", observerTextSanitizer.sanitizeForObserverView(st, player, copy.path("text").asText()));
                }
                cleanOptions.add(copy);
            } else {
                cleanOptions.add(option);
            }
        }
        return new Sanitized(cleanNarration, cleanOptions);
    }

    /** 硬性检查：未解锁事实的 keywords 命中叙事或选项 → 返回违规说明（空串=通过）；归一化匹配防拆字绕过。 */
    private String lockedFactViolation(SaveState st, String narration, JsonNode optionsNode) {
        String narrText = narration == null ? "" : narration;
        String optText = optionText(optionsNode);
        if (narrText.isBlank() && optText.isBlank()) return "";
        SaveStateData data = SaveStateData.of(st);
        String arcId = data.activeArc();
        int ord = data.nodeOrd();
        List<ArcNode> nodes = arcStore.findNodesByArcIdOrderByOrdAsc(arcId);
        Set<String> passed = new HashSet<>();
        for (int i = 0; i < Math.min(ord + 1, nodes.size()); i++) passed.add(nodes.get(i).getId());
        String normNarr = SecretMatcher.normalize(narrText);
        String normOpt = SecretMatcher.normalize(optText);
        StringBuilder sb = new StringBuilder();
        for (WorldFact f : contentStore.findAllWorldFacts()) {
            if (f.getLockedUntil() == null || passed.contains(f.getLockedUntil())) continue;
            List<String> terms = new ArrayList<>();
            if (f.getKeywords() != null && !f.getKeywords().isBlank()) {
                for (String kw : f.getKeywords().split(",")) {
                    String k = kw.trim();
                    if (!k.isEmpty()) terms.add(k);
                }
            } else if (f.getText() != null && !f.getText().isBlank()) {
                terms.add(f.getText().trim());
            }
            for (String term : terms) {
                boolean hit = SecretMatcher.containsTerm(narrText, normNarr, term)
                        || SecretMatcher.containsTerm(optText, normOpt, term);
                if (hit) {
                    sb.append(PromptLabels.get("turn_pipeline.055")).append(term)
                      .append(PromptLabels.get("turn_pipeline.056")).append(f.getLockedUntil())
                      .append(PromptLabels.get("turn_pipeline.057"));
                }
            }
        }
        return sb.toString();
    }

    private String optionText(JsonNode optionsNode) {
        if (optionsNode == null || !optionsNode.isArray()) return "";
        StringBuilder sb = new StringBuilder();
        for (JsonNode option : optionsNode) {
            if (option == null || !option.isObject()) continue;
            String text = option.path("text").asText("");
            if (!text.isBlank()) sb.append(text).append(' ');
        }
        return sb.toString();
    }

}
