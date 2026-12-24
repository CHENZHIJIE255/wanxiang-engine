package com.wanxiang.engine.service.character;

import com.fasterxml.jackson.databind.JsonNode;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.shared.Control;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.ActorLocationService;
import com.wanxiang.engine.service.PrivateMessageService;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.state.SaveStateData;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 角色 Agent 选角策略：显式名单优先，其次 facts 中已知角色、玩家输入点名的在场角色；0–3 个上限 */
@Service
@RequiredArgsConstructor
public class CharacterAgentSelector {

    private final ActorReader actorReader;
    private final CharacterViewBuilder viewBuilder;
    private final KnowledgeService knowledgeService;
    private final ActorLocationService actorLocationService;
    private final CharacterGoalService characterGoalService;
    private final PrivateMessageService privateMessageService;

    @Value("${wanxiang.agent.enabled:true}")
    private boolean agentEnabled;

    @Value("${wanxiang.agent.max-actors:3}")
    private int maxActors;

    public List<String> selectActors(SaveState st, JsonNode factRoot, JsonNode facts, String input) {
        if (!agentEnabled) return List.of();
        LinkedHashSet<String> chosen = new LinkedHashSet<>();
        // 有待回应劝说提案的角色优先被选中（下一回合要自己决定是否修改目标）
        for (String targetId : characterGoalService.pendingProposalTargetIds(st)) {
            ActorView target = actorReader.find(targetId).orElse(null);
            if (target != null && target.control() == Control.AI) addIfEligible(st, targetId, chosen, true);
        }
        // 有未读私聊的角色也优先被选中（下一回合回应私聊）
        for (String targetId : privateMessageService.pendingTargetIds(st)) {
            ActorView target = actorReader.find(targetId).orElse(null);
            // 私聊是远程通讯：收件人即使远程/跨地区/暂时离队也应被选入以响应消息
            if (target != null && target.control() == Control.AI) addIfEligible(st, targetId, chosen, true, true);
        }
        // 向当前角色提出/刚被接受的 AI 提议方优先选入，让其看到回应并记得兑现自己的承诺
        if (st.getPlayerId() != null && !st.getPlayerId().isBlank()) {
            for (String senderId : characterGoalService.recentProposalSenderIds(st, st.getPlayerId())) {
                ActorView sender = actorReader.find(senderId).orElse(null);
                if (sender != null && sender.control() == Control.AI) addIfEligible(st, senderId, chosen, true);
            }
        }
        JsonNode explicit = factRoot == null ? null : factRoot.path("character_agents");
        if (explicit == null || explicit.isMissingNode() || explicit.isNull()) {
            explicit = factRoot == null ? null : factRoot.path("deltas").path("character_agents");
        }
        if (explicit != null && explicit.isArray()) {
            for (JsonNode n : explicit) addIfEligible(st, n.asText(""), chosen, true);
        }
        if (facts != null && facts.isArray()) {
            for (JsonNode f : facts) {
                if ("hidden".equals(f.path("visible").asText("full"))) continue;
                String key = f.path("actor").asText("");
                ActorView a = actorReader.find(key).orElse(null);
                if (a != null && knowledgeService.knownToPlayerView(a, st)) addIfEligible(st, a.id(), chosen, false);
            }
        }
        if (input != null && !input.isBlank()) {
            Set<String> onScene = viewBuilder.onSceneActorIds(st);
            for (String id : onScene) {
                ActorView a = actorReader.find(id).orElse(null);
                if (a == null || a.control() != Control.AI) continue;
                if (a.transientActor()) continue;
                if (mentions(input, a)) addIfEligible(st, a.id(), chosen, false);
            }
        }
        List<String> out = new ArrayList<>();
        int limit = Math.max(0, Math.min(maxActors, 5));
        for (String id : chosen) {
            if (out.size() >= limit) break;
            out.add(id);
        }
        return out;
    }

    private boolean mentions(String input, ActorView a) {
        if (a.name() != null && !a.name().isBlank() && input.contains(a.name())) return true;
        for (String alias : a.aliases()) {
            if (alias != null && input.contains(alias)) return true;
        }
        Object pn = knowledgeService.publicInfoView(a).get("publicName");
        return pn != null && !String.valueOf(pn).isBlank() && input.contains(String.valueOf(pn));
    }

    private void addIfEligible(SaveState st, String key, Set<String> chosen, boolean explicit) {
        addIfEligible(st, key, chosen, explicit, false);
    }

    private void addIfEligible(SaveState st, String key, Set<String> chosen, boolean explicit, boolean ignoreReachability) {
        ActorView a = actorReader.find(key).orElse(null);
        if (a == null) return;
        if (!isEligible(st, a, explicit, ignoreReachability)) return;
        chosen.add(a.id());
    }

    private boolean isEligible(SaveState st, ActorView a, boolean explicit, boolean ignoreReachability) {
        if (a.kind() != ActorKind.INDIVIDUAL || a.control() != Control.AI) return false;
        if (a.id().equals(st.getPlayerId())) return false;
        SaveStateData data = SaveStateData.of(st);
        Map<String, Object> status = data.npcStatus();
        Object stv = status.get(a.name());
        if ("captured".equals(stv) || "dead".equals(stv) || "left".equals(stv)) return false;
        if (ignoreReachability) return true;
        if (viewBuilder.isRemoteActorView(a)) return false;
        Map<String, Object> pst = data.partyStatus();
        boolean isParty = data.party().contains(a.id());
        if (!isParty) {
            String playerRegion = actorLocationService.currentPlayerRegionId(st);
            String actorRegion = actorLocationService.effectiveRegionIdView(st, a);
            if (!playerRegion.isBlank() && !actorRegion.isBlank() && !actorRegion.equals(playerRegion)) return false;
        }
        boolean transientActor = a.transientActor();
        if (isParty || transientActor) {
            Object pe = pst.get(a.name());
            if (pe instanceof Map<?, ?> em && !"with".equals(String.valueOf(em.get("mode")))) return false;
            return true;
        }
        return explicit || knowledgeService.knownToPlayerView(a, st);
    }
}
