package com.wanxiang.engine.service.combat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.combat.ActionTargetMode;
import com.wanxiang.engine.domain.combat.CombatActionRequest;
import com.wanxiang.engine.domain.combat.CombatLegalAction;
import com.wanxiang.engine.domain.combat.CombatLegalActions;
import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.domain.combat.CombatantState;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.LlmGateway;
import com.wanxiang.engine.service.knowledge.KnowledgeValidator;
import com.wanxiang.engine.service.scenario.ScenarioPromptService;
import com.wanxiang.engine.service.store.ActorStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 可选 LLM 战斗行动选择：只允许在引擎枚举的 legalActions 里选动作/目标；
 * 输出经门禁与合法性复核，失败/非法/泄密一律跳过，由 CombatAiService 回退确定性选择。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CombatActionLlmSelector {

    private static final Set<String> ALLOWED_FIELDS = Set.of("actionId", "targetIds", "reason");

    private final ScenarioPromptService scenarioPromptService;
    private final LlmGateway llmGateway;
    private final ObjectMapper om;
    private final KnowledgeValidator knowledgeValidator;
    private final ActorStore actorStore;

    @Value("${wanxiang.combat.ai-action-enabled:false}")
    private boolean enabled = false;

    public Optional<CombatActionRequest> choose(SaveState save, CombatState state, CombatLegalActions legal) {
        if (!enabled || save == null || state == null || legal == null || legal.actions().isEmpty()) {
            return Optional.empty();
        }
        if (legal.actorId().isBlank()) return Optional.empty();
        String system = scenarioPromptService.loadPrompt("combat_action.txt");
        if (system == null || system.isBlank()) return Optional.empty();
        try {
            String raw = llmGateway.chat(save, "combat_action:" + legal.actorId(), system,
                    buildUserPrompt(state, legal, scenarioPromptService.isEnglish()));
            return parseAndValidate(save, legal.actorId(), legal, raw);
        } catch (Exception e) {
            log.warn("战斗行动 LLM 选择失败（{}），回退确定性选择：{}", legal.actorId(), e.getMessage());
            return Optional.empty();
        }
    }

    private Optional<CombatActionRequest> parseAndValidate(SaveState save, String actorId,
                                                           CombatLegalActions legal, String raw) {
        if (raw == null || raw.isBlank()) return Optional.empty();
        JsonNode root;
        try {
            root = om.readTree(stripFence(raw));
        } catch (Exception e) {
            log.info("战斗行动 LLM 输出不是合法 JSON：{}", e.getMessage());
            return Optional.empty();
        }
        if (root == null || !root.isObject()) return Optional.empty();
        var fields = root.fieldNames();
        while (fields.hasNext()) {
            if (!ALLOWED_FIELDS.contains(fields.next())) return Optional.empty();
        }
        String actionId = root.path("actionId").asText("").trim();
        CombatLegalAction option = legal.actions().stream()
                .filter(a -> a.actionId().equals(actionId)).findFirst().orElse(null);
        if (option == null) return Optional.empty();
        List<String> targetIds = new ArrayList<>();
        JsonNode targetNode = root.path("targetIds");
        if (targetNode.isArray()) {
            for (JsonNode item : targetNode) {
                String id = item.asText("").trim();
                if (!id.isBlank()) targetIds.add(id);
            }
        } else if (!targetNode.isMissingNode() && !targetNode.isNull()) {
            return Optional.empty();
        }
        if (option.targetMode() == ActionTargetMode.SINGLE_OPPONENT) {
            if (targetIds.size() != 1 || !option.legalTargetIds().contains(targetIds.get(0))) return Optional.empty();
        } else if (!targetIds.isEmpty()) {
            return Optional.empty();
        }
        String reason = root.path("reason").asText("").trim();
        if (reason.length() > 100) reason = reason.substring(0, 100);
        if (!reason.isBlank()) {
            Actor actor = actorStore.findById(actorId).orElse(null);
            if (actor == null) return Optional.empty();
            List<String> leaks = knowledgeValidator.checkAgentOutput(save, actor, reason, Set.of());
            if (!leaks.isEmpty()) {
                log.info("战斗行动 reason 被知识门禁拦截（{}）：{}", actorId, String.join("；", leaks));
                return Optional.empty();
            }
        }
        try {
            return Optional.of(new CombatActionRequest(actorId, actionId, targetIds, reason));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private String buildUserPrompt(CombatState state, CombatLegalActions legal, boolean english) {
        String actorId = legal.actorId();
        CombatantState self = state.combatant(actorId).orElse(null);
        StringBuilder sb = new StringBuilder();
        if (english) {
            sb.append("Encounter: ").append(state.encounterId()).append(", round: ").append(state.roundNo()).append('\n');
            if (self != null) {
                sb.append("Active actor: ").append(self.name()).append(" (").append(self.actorId()).append("), HP ")
                        .append(self.currentHp()).append('/').append(self.maxHp());
                if (!self.statusIds().isEmpty()) sb.append(", statuses: ").append(String.join(", ", self.statusIds()));
                sb.append('\n');
            }
            sb.append("Combatants:\n");
            for (CombatantState c : state.combatants()) {
                if (c == null) continue;
                sb.append("- ").append(c.name()).append(" (").append(c.actorId()).append("), side=")
                        .append(c.side()).append(", HP ").append(c.currentHp()).append('/').append(c.maxHp());
                if (!c.statusIds().isEmpty()) sb.append(", statuses: ").append(String.join(", ", c.statusIds()));
                sb.append('\n');
            }
            sb.append("Legal actions:\n");
            for (CombatLegalAction action : legal.actions()) {
                sb.append("- ").append(action.actionId()).append(" (").append(action.name()).append("), targetMode=")
                        .append(action.targetMode());
                if (!action.legalTargetIds().isEmpty()) {
                    List<String> names = new ArrayList<>();
                    for (String id : action.legalTargetIds()) {
                        CombatantState c = state.combatant(id).orElse(null);
                        names.add(c == null ? id : c.name() + " (" + id + ")");
                    }
                    sb.append(", legalTargets=[").append(String.join(", ", names)).append(']');
                }
                sb.append('\n');
            }
            List<String> recent = CombatLogNarrator.highlights(state, 5);
            if (!recent.isEmpty()) {
                sb.append("Recent confirmed combat log:\n");
                for (String line : recent) sb.append("- ").append(line).append('\n');
            }
        } else {
            sb.append("遭遇：").append(state.encounterId()).append("，第 ").append(state.roundNo()).append(" 轮\n");
            if (self != null) {
                sb.append("当前行动者：").append(self.name()).append("（").append(self.actorId()).append("），HP ")
                        .append(self.currentHp()).append('/').append(self.maxHp());
                if (!self.statusIds().isEmpty()) sb.append("，状态：").append(String.join("、", self.statusIds()));
                sb.append('\n');
            }
            sb.append("参战者：\n");
            for (CombatantState c : state.combatants()) {
                if (c == null) continue;
                sb.append("- ").append(c.name()).append("（").append(c.actorId()).append("），side=")
                        .append(c.side()).append("，HP ").append(c.currentHp()).append('/').append(c.maxHp());
                if (!c.statusIds().isEmpty()) sb.append("，状态：").append(String.join("、", c.statusIds()));
                sb.append('\n');
            }
            sb.append("合法行动：\n");
            for (CombatLegalAction action : legal.actions()) {
                sb.append("- ").append(action.actionId()).append("（").append(action.name()).append("），targetMode=")
                        .append(action.targetMode());
                if (!action.legalTargetIds().isEmpty()) {
                    List<String> names = new ArrayList<>();
                    for (String id : action.legalTargetIds()) {
                        CombatantState c = state.combatant(id).orElse(null);
                        names.add(c == null ? id : c.name() + "（" + id + "）");
                    }
                    sb.append("，合法目标=[").append(String.join("、", names)).append(']');
                }
                sb.append('\n');
            }
            List<String> recent = CombatLogNarrator.highlights(state, 5);
            if (!recent.isEmpty()) {
                sb.append("最近已确认战斗日志：\n");
                for (String line : recent) sb.append("- ").append(line).append('\n');
            }
        }
        return sb.toString().trim();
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
