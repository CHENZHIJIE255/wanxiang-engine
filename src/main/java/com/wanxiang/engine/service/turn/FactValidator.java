package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.prompt.PromptLabels;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 校验并规范化事实层输出：
 * - facts 非空、每条 actor 绑定角色卡、必须包含主角；
 * - 每条 fact 规范出 perceived_by（真正知道该事实的角色集合；主角只是普通观察者之一）
 *   与 visible（玩家视角：full/partial/hidden），并保证二者一致：
 *   visible=full/partial 必含玩家，hidden 必不含玩家。
 */
@Service
@RequiredArgsConstructor
public class FactValidator {

    private final ActorReader actorReader;

    /** 返回 null 表示通过；否则返回给模型看的修正说明 */
    public String validateAndNormalizeFacts(JsonNode facts, JsonNode deltas, String playerId) {
        if (facts == null || !facts.isArray()) return PromptLabels.get("fact_validator.001");
        ActorView playerActor = actorReader.find(playerId).orElse(null);
        String playerName = playerActor == null || playerActor.name() == null || playerActor.name().isBlank()
                ? PromptLabels.get("fact_validator.002") : playerActor.name();
        if (facts.isEmpty()) return PromptLabels.get("fact_validator.003") + playerName + PromptLabels.get("fact_validator.004");
        boolean hasPlayerFact = false;
        Set<String> pending = new HashSet<>();
        if (deltas != null) for (JsonNode na : deltas.path("new_actors")) {
            String nm = na.path("name").asText("").trim();
            if (!nm.isBlank()) pending.add(nm);
        }
        StringBuilder problems = new StringBuilder();
        for (JsonNode f : facts) {
            if (!f.isObject()) continue;
            ObjectNode fact = (ObjectNode) f;
            String actor = fact.path("actor").asText("").trim();
            if (actor.isEmpty()) {
                problems.append(PromptLabels.get("fact_validator.005")).append(playerName).append("=").append(playerId).append(PromptLabels.get("fact_validator.006"));
                continue;
            }
            if (actor.equals(PromptLabels.get("fact_validator.007")) || actor.equals(PromptLabels.get("fact_validator.008")) || actor.equals("anonymous") || actor.equals(PromptLabels.get("fact_validator.009"))) {
                problems.append(PromptLabels.get("fact_validator.010")).append(actor).append(PromptLabels.get("fact_validator.011"));
                continue;
            }
            ActorView a = actorReader.find(actor).orElse(null);
            if (a == null) {
                if (pending.contains(actor)) {
                    // 本回合 new_actors 里刚登记，下一步落库；先规范感知者与玩家视角
                    fact.put("actor", actor);
                    if (fact.path("name").asText("").isBlank()) fact.put("name", actor);
                    normalizePerception(fact, null, actor, playerId);
                    continue;
                }
                problems.append(PromptLabels.get("fact_validator.012")).append(actor).append(PromptLabels.get("fact_validator.013"));
                continue;
            }
            fact.put("actor", a.id());
            if (fact.path("name").asText("").isBlank()) fact.put("name", a.name());
            normalizePerception(fact, a.id(), a.name(), playerId);
            if (a.id().equals(playerId)) hasPlayerFact = true;
        }
        if (!hasPlayerFact) {
            problems.append(PromptLabels.get("fact_validator.014")).append(playerName).append(PromptLabels.get("fact_validator.015")).append(playerId)
                    .append(PromptLabels.get("fact_validator.016")).append(playerName)
                    .append(PromptLabels.get("fact_validator.017"));
        }
        return problems.length() == 0 ? null : problems.toString();
    }

    /** 审校 facts_patch 之后重新规范化事实的 actor / visible / perceived_by 一致性 */
    public void normalizePerceptionForFacts(JsonNode facts, String playerId) {
        if (facts == null || !facts.isArray()) return;
        for (JsonNode f : facts) {
            if (!f.isObject()) continue;
            ObjectNode fact = (ObjectNode) f;
            ActorView a = actorReader.find(fact.path("actor").asText("")).orElse(null);
            if (a == null) continue;
            fact.put("actor", a.id());
            if (fact.path("name").asText("").isBlank()) fact.put("name", a.name());
            normalizePerception(fact, a.id(), a.name(), playerId);
        }
    }

    /** 规范化 perceived_by + visible：玩家也只是普通观察者；hidden 不包含玩家，full/partial 必含玩家 */
    private void normalizePerception(ObjectNode fact, String actorId, String actorName, String playerId) {
        String vis = fact.path("visible").asText("").trim().toLowerCase();
        boolean hadPerceived = fact.path("perceived_by").isArray();
        LinkedHashSet<String> observers = new LinkedHashSet<>();
        if (hadPerceived) {
            for (JsonNode n : fact.path("perceived_by")) {
                String raw = n.asText("").trim();
                if (raw.isEmpty()) continue;
                ActorView o = actorReader.find(raw).orElse(null);
                if (o != null) observers.add(o.id());
            }
        }
        if (vis.isBlank()) vis = hadPerceived ? (observers.contains(playerId) ? "full" : "hidden") : "full";
        if ("hidden".equals(vis)) {
            observers.remove(playerId);
            if (actorId != null) {
                if (!actorId.equals(playerId)) observers.add(actorId);
            } else if (actorName != null && !actorName.isBlank()) {
                observers.add(actorName);
            }
        } else {
            if (!"partial".equals(vis)) vis = "full";
            observers.add(playerId);
            if (actorId != null) observers.add(actorId);
            else if (actorName != null && !actorName.isBlank()) observers.add(actorName);
        }
        fact.put("visible", vis);
        ArrayNode arr = fact.putArray("perceived_by");
        for (String id : observers) arr.add(id);
    }
}
