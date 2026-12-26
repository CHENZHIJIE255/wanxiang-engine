package com.wanxiang.engine.service.combat;

import com.fasterxml.jackson.databind.JsonNode;
import com.wanxiang.engine.domain.agent.AgentContribution;
import com.wanxiang.engine.domain.agent.CombatInitiation;
import com.wanxiang.engine.domain.actor.ActorCombatProfile;
import com.wanxiang.engine.domain.combat.CombatEndEvaluator;
import com.wanxiang.engine.domain.combat.CombatStartProposal;
import com.wanxiang.engine.domain.combat.CombatantState;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.character.CharacterViewBuilder;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.state.SaveStateData;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Story/角色 Agent 战斗发起提案解析：只输出 typed CombatStartProposal，不直接改状态。
 * 目标必须可解析、在场/可感知、未失能（HP>0 且无终局状态/不在 captured|dead|left）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CombatInitiatorService {

    private final ActorReader actorReader;
    private final CharacterViewBuilder viewBuilder;

    /** 玩家 Story 输入触发：读取事实层输出 deltas.combat_start，发起者固定为主角。 */
    public Optional<CombatStartProposal> fromFactOut(SaveState st, JsonNode factOut) {
        if (st == null || factOut == null) return Optional.empty();
        String initiatorId = st.getPlayerId();
        if (initiatorId == null || initiatorId.isBlank()) return Optional.empty();
        JsonNode node = factOut.path("deltas").path("combat_start");
        if (node.isMissingNode() || node.isNull() || !node.isObject() || node.isEmpty()) {
            node = factOut.path("combat_start");
        }
        if (node.isMissingNode() || node.isNull() || !node.isObject() || node.isEmpty()) return Optional.empty();
        List<String> targets = strings(node, "targets", "targetIds");
        List<String> initiatorAllies = strings(node, "initiatorAllyIds", "initiatorAllies");
        List<String> targetAllies = strings(node, "targetAllyIds", "targetAllies");
        String reason = node.path("reason").asText("").trim();
        return resolve(st, initiatorId, targets, initiatorAllies, targetAllies, reason, factOut.path("facts"));
    }

    /** 角色 Agent 触发：按贡献顺序取第一条合法战斗发起提案。 */
    public Optional<CombatStartProposal> fromContributions(SaveState st, List<AgentContribution> contributions,
                                                           JsonNode facts) {
        if (st == null || contributions == null || contributions.isEmpty()) return Optional.empty();
        for (AgentContribution contribution : contributions) {
            if (contribution == null || contribution.combatInitiations() == null) continue;
            for (CombatInitiation initiation : contribution.combatInitiations()) {
                if (initiation == null) continue;
                Optional<CombatStartProposal> proposal = resolve(st, contribution.actorId(),
                        initiation.targets(), initiation.initiatorAllyIds(), initiation.targetAllyIds(),
                        initiation.reason(), facts);
                if (proposal.isPresent()) return proposal;
            }
        }
        return Optional.empty();
    }

    private Optional<CombatStartProposal> resolve(SaveState st, String initiatorId, List<String> rawTargets,
                                                  List<String> rawInitiatorAllies, List<String> rawTargetAllies,
                                                  String reason, JsonNode facts) {
        ActorView initiator = actorReader.find(initiatorId).orElse(null);
        Set<String> onScene = viewBuilder.onSceneActorIds(st);
        if (!eligibleInitiator(st, initiator, onScene, facts)) {
            log.info("忽略战斗发起提案：发起者不可行动或不在场（{}）", initiatorId);
            return Optional.empty();
        }
        Set<String> used = new LinkedHashSet<>();
        used.add(initiator.id());
        List<String> targets = resolveList(st, initiator.id(), rawTargets, onScene, facts, used);
        if (targets.isEmpty()) {
            log.info("忽略战斗发起提案：没有合法目标（发起者 {}）", initiatorId);
            return Optional.empty();
        }
        List<String> initiatorAllies = resolveList(st, initiator.id(), rawInitiatorAllies, onScene, facts, used);
        List<String> targetAllies = resolveList(st, initiator.id(), rawTargetAllies, onScene, facts, used);
        try {
            return Optional.of(new CombatStartProposal(initiator.id(), targets, initiatorAllies, targetAllies, reason));
        } catch (IllegalArgumentException e) {
            log.info("忽略非法战斗发起提案（发起者 {}）：{}", initiatorId, e.getMessage());
            return Optional.empty();
        }
    }

    private boolean eligibleInitiator(SaveState st, ActorView actor, Set<String> onScene, JsonNode facts) {
        if (actor == null || actor.kind() != ActorKind.INDIVIDUAL) return false;
        if (!isActiveCombatant(st, actor)) return false;
        if (onScene.contains(actor.id())) return true;
        return appearsInFacts(facts, actor.id());
    }

    private boolean eligibleTarget(SaveState st, ActorView actor, String initiatorId,
                                   Set<String> onScene, JsonNode facts) {
        if (actor == null || actor.kind() != ActorKind.INDIVIDUAL) return false;
        if (actor.id().equals(initiatorId)) return false;
        if (actor.remote()) return false;
        if (!isActiveCombatant(st, actor)) return false;
        if (onScene.contains(actor.id())) return true;
        if (perceivedByFacts(facts, initiatorId, actor.id())) return true;
        return mentionedInFacts(facts, initiatorId, actor);
    }

    private boolean isActiveCombatant(SaveState st, ActorView actor) {
        Map<String, Object> npcStatus = SaveStateData.of(st).npcStatus();
        Object status = npcStatus.get(actor.name());
        if ("captured".equals(status) || "dead".equals(status) || "left".equals(status)) return false;
        ActorCombatProfile profile = actor.data().combatProfile();
        CombatantState probe = new CombatantState(actor.id(), actor.name(), "probe",
                profile.currentHp(), profile.maxHp(), profile.statusIds());
        return CombatEndEvaluator.isActive(probe);
    }

    private List<String> resolveList(SaveState st, String initiatorId, List<String> raw, Set<String> onScene,
                                     JsonNode facts, Set<String> used) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        for (String value : raw) {
            ActorView actor = actorReader.find(value).orElse(null);
            if (actor == null) continue;
            if (!used.add(actor.id())) continue;
            if (!eligibleTarget(st, actor, initiatorId, onScene, facts)) continue;
            out.add(actor.id());
        }
        return out;
    }

    private static boolean appearsInFacts(JsonNode facts, String actorId) {
        if (facts == null || !facts.isArray()) return false;
        for (JsonNode f : facts) {
            if (!f.isObject()) continue;
            if (actorId.equals(f.path("actor").asText(""))) return true;
        }
        return false;
    }

    private static boolean perceivedByFacts(JsonNode facts, String observerId, String targetId) {
        if (facts == null || !facts.isArray()) return false;
        for (JsonNode f : facts) {
            if (!f.isObject()) continue;
            if (!targetId.equals(f.path("actor").asText(""))) continue;
            if (perceivesFact(f, observerId)) return true;
        }
        return false;
    }

    private static boolean mentionedInFacts(JsonNode facts, String observerId, ActorView actor) {
        if (facts == null || !facts.isArray()) return false;
        List<String> names = new ArrayList<>();
        if (actor.name() != null && !actor.name().isBlank()) names.add(actor.name());
        if (actor.publicName() != null && !actor.publicName().isBlank() && !names.contains(actor.publicName())) {
            names.add(actor.publicName());
        }
        for (String alias : actor.aliases()) {
            if (alias != null && !alias.isBlank() && !names.contains(alias)) names.add(alias);
        }
        for (JsonNode f : facts) {
            if (!f.isObject() || !perceivesFact(f, observerId)) continue;
            String text = f.path("did").asText("") + " " + f.path("result").asText("") + " "
                    + f.path("player_sees").asText("") + " " + f.path("name").asText("");
            for (String name : names) {
                if (!name.isBlank() && text.contains(name)) return true;
            }
        }
        return false;
    }

    private static boolean perceivesFact(JsonNode fact, String observerId) {
        JsonNode perceived = fact.path("perceived_by");
        if (perceived.isArray()) {
            for (JsonNode id : perceived) {
                if (observerId.equals(id.asText(""))) return true;
            }
        }
        return false;
    }

    private static List<String> strings(JsonNode node, String... keys) {
        for (String key : keys) {
            JsonNode value = node.path(key);
            if (value.isMissingNode() || value.isNull()) continue;
            List<String> out = new ArrayList<>();
            if (value.isTextual()) {
                String text = value.asText("").trim();
                if (!text.isBlank()) out.add(text);
            } else if (value.isArray()) {
                for (JsonNode item : value) {
                    String text = item.asText("").trim();
                    if (!text.isBlank() && !out.contains(text) && out.size() < 8) out.add(text);
                }
            }
            if (!out.isEmpty()) return out;
        }
        return List.of();
    }
}
