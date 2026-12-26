package com.wanxiang.engine.service.combat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.combat.CombatMemoryDraft;
import com.wanxiang.engine.domain.combat.CombatOutcome;
import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.LlmGateway;
import com.wanxiang.engine.service.knowledge.KnowledgeValidator;
import com.wanxiang.engine.service.scenario.ScenarioPromptService;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.state.ActorData;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 战斗记忆 LLM 精练层：事务外为每个 AI 参战者生成一条主观记忆提案；
 * 只接受通过格式/长度/秘密/未知角色门禁的提案，失败自动省略并回退确定性模板。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CombatMemoryService {

    private static final int MAX_NOTE_CHARS = 240;
    private static final int MAX_EMOTION_CHARS = 20;
    private static final Set<String> ALLOWED_FIELDS = Set.of("note", "emotion", "salience");

    private final CombatMemoryDigestBuilder digestBuilder;
    private final ScenarioPromptService scenarioPromptService;
    private final LlmGateway llmGateway;
    private final ObjectMapper om;
    private final KnowledgeValidator knowledgeValidator;
    private final ActorStore actorStore;

    @Value("${wanxiang.combat.ai-memory-enabled:false}")
    private boolean enabled = false;

    public List<CombatMemoryDraft> generate(SaveState save, CombatState finalState, CombatOutcome outcome) {
        if (!enabled || save == null || finalState == null || outcome == null) return List.of();
        List<CombatMemoryDigest> digests = digestBuilder.buildAll(finalState, outcome);
        if (digests.isEmpty()) return List.of();
        String system = scenarioPromptService.loadPrompt("combat_memory.txt");
        if (system == null || system.isBlank()) return List.of();
        boolean english = scenarioPromptService.isEnglish();
        List<CombatMemoryDraft> out = new ArrayList<>();
        for (CombatMemoryDigest digest : digests) {
            try {
                String raw = llmGateway.chat(save, "combat_memory:" + digest.actorId(), system,
                        digest.toPromptText(english));
                CombatMemoryDraft draft = parseAndGate(save, digest, raw);
                if (draft != null) out.add(draft);
            } catch (Exception e) {
                log.warn("战斗记忆生成失败（{}），将回退确定性模板：{}", digest.actorId(), e.getMessage());
            }
        }
        return out;
    }

    private CombatMemoryDraft parseAndGate(SaveState save, CombatMemoryDigest digest, String raw) {
        if (raw == null || raw.isBlank()) return null;
        JsonNode root;
        try {
            root = om.readTree(stripFence(raw));
        } catch (Exception e) {
            log.info("战斗记忆输出不是合法 JSON（{}）：{}", digest.actorId(), e.getMessage());
            return null;
        }
        if (root == null || !root.isObject()) return null;
        var fields = root.fieldNames();
        while (fields.hasNext()) {
            String field = fields.next();
            if (!ALLOWED_FIELDS.contains(field)) {
                log.info("战斗记忆输出包含未允许字段（{}）：{}", digest.actorId(), field);
                return null;
            }
        }
        String note = root.path("note").asText("").trim();
        if (note.isBlank() || note.length() > MAX_NOTE_CHARS) return null;
        String emotion = root.path("emotion").asText("").trim();
        if (emotion.length() > MAX_EMOTION_CHARS) return null;
        double salience = 0.75;
        JsonNode salienceNode = root.path("salience");
        if (salienceNode.isNumber()) {
            double value = salienceNode.asDouble();
            if (Double.isNaN(value) || value < 0.0 || value > 1.0) return null;
            salience = Math.max(0.4, Math.min(0.9, value));
        } else if (!salienceNode.isMissingNode() && !salienceNode.isNull()) {
            return null;
        }
        if (mentionsUnknownActor(save, digest, note + " " + emotion)) {
            log.info("战斗记忆输出提到摘要外角色（{}），已拒绝", digest.actorId());
            return null;
        }
        Actor observer = actorStore.findById(digest.actorId()).orElse(null);
        if (observer == null) return null;
        List<String> leaks = knowledgeValidator.checkAgentOutput(save, observer, note + "\n" + emotion, Set.of());
        if (!leaks.isEmpty()) {
            log.warn("战斗记忆输出被知识门禁拦截（{}）：{}", digest.actorId(), String.join("；", leaks));
            return null;
        }
        return new CombatMemoryDraft(digest.actorId(), note, emotion, salience, true);
    }

    private boolean mentionsUnknownActor(SaveState save, CombatMemoryDigest digest, String text) {
        Set<String> allowed = new LinkedHashSet<>(digest.visibleActorIds());
        allowed.add(digest.actorId());
        for (Actor actor : actorStore.findByKind(ActorKind.INDIVIDUAL)) {
            if (actor == null || actor.getId() == null) continue;
            if (allowed.contains(actor.getId())) continue;
            ActorData data = ActorData.of(actor);
            List<String> names = new ArrayList<>();
            if (actor.getName() != null && !actor.getName().isBlank()) names.add(actor.getName());
            if (!data.publicName().isBlank()) names.add(data.publicName());
            names.addAll(data.aliases());
            for (String name : names) {
                if (name != null && name.length() >= 2 && text.contains(name)) return true;
            }
        }
        return false;
    }

    private static String stripFence(String raw) {
        String s = raw.trim();
        if (s.startsWith("```")) {
            int first = s.indexOf('\n');
            if (first >= 0) s = s.substring(first + 1);
            if (s.endsWith("```")) s = s.substring(0, s.length() - 3);
        }
        return s.trim();
    }
}
