package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.ActorLocationService;
import com.wanxiang.engine.service.EndingResolver;
import com.wanxiang.engine.service.EventReactionService;
import com.wanxiang.engine.service.NpcStatusService;
import com.wanxiang.engine.service.PartyStateService;
import com.wanxiang.engine.service.RegionHierarchy;
import com.wanxiang.engine.service.SideQuestService;
import com.wanxiang.engine.service.StateData;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.TransientActorService;
import com.wanxiang.engine.service.WorldIntentService;
import com.wanxiang.engine.service.prompt.PromptLabels;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** 回合世界状态落库：好感、道具/flag/信念、NPC/队伍状态、位置与支线。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TurnWorldApplier {

    private final TurnStateApplier turnStateApplier;
    private final TransientActorService transientActorService;
    private final WorldIntentService worldIntentService;
    private final EventReactionService eventReactionService;
    private final NpcStatusService npcStatusService;
    private final PartyStateService partyStateService;
    private final ActorStore actorStore;
    private final ActorLocationService actorLocationService;
    private final SideQuestService sideQuestService;
    private final EndingResolver endingResolver;
    private final ObjectMapper om;

    public void sanitizeNpcStatus(SaveState st) {
        npcStatusService.sanitizeNpcStatus(st);
    }

    public void apply(SaveState st, String input, String narration, JsonNode facts, JsonNode deltas,
                      String firstSummary, String evidence) {
        // 好感（NPC 对玩家）
        SaveStateData data = SaveStateData.of(st);
        String deed = PromptLabels.get("turn_pipeline.050") + (data.turnNo() + 1)
                + PromptLabels.get("turn_pipeline.051")
                + StateData.trim(firstSummary != null ? firstSummary : input, 50);
        turnStateApplier.applyAffinity(st, deltas.path("affinity"), deed);

        // 道具 / flags / 信念更新 / 新角色登记 / 本局设定
        turnStateApplier.applyDynamicFacts(st, deltas.path("new_facts"));
        turnStateApplier.applyItems(st, deltas.path("items"));
        turnStateApplier.applyFlags(st, filterEndingFlags(st, deltas, evidence));
        turnStateApplier.applyBeliefUpdates(st, deltas.path("belief_updates"));
        transientActorService.registerNewActors(deltas.path("new_actors"), st);
        worldIntentService.startIntents(st, deltas.path("intents"));
        int intentUpdates = worldIntentService.applyIntentUpdates(st, deltas.path("intent_updates"));
        if (intentUpdates > 0) log.info(PromptLabels.get("turn_pipeline.052"), intentUpdates);
        // 事件反应规则（剧本数据驱动：flags / affinity / facts / intents）
        eventReactionService.apply(st, deltas);

        // NPC 状态（captured/dead/left/free）：模型显式给出 + 引擎按句子兜底识别
        npcStatusService.applyNpcStatus(st, deltas.path("npc_status"), narration);
        partyStateService.applyPartyStatus(st, deltas.path("party_status"));
        transientActorService.touchTransientActors(st, narration);
        transientActorService.expireTransientActors(st);

        // 位置与当前场面
        String loc = deltas.path("location").asText("");
        if (!loc.isBlank()) {
            String locTrim = loc.trim();
            data.location(locTrim);
            List<Actor> allRegions = actorStore.findByKind(ActorKind.REGION);
            Actor bestRegion = RegionHierarchy.resolveBest(allRegions, locTrim, st.getLocationId());
            if (bestRegion != null) {
                st.setLocationId(bestRegion.getId());
                recordVisitedRegion(st, bestRegion, allRegions);
            }
        }
        data.lastScene(narration.length() > 500 ? narration.substring(0, 500) : narration);
        data.lastFacts(om.convertValue(facts, List.class));
        actorLocationService.applyUpdates(st, deltas.path("actor_locations"));
        sideQuestService.processTurn(st, deltas, facts, narration);
    }

    /** 清除模型写入但本回合事实/叙事没有证据的结局 flag（防止模型提前凑结局） */
    private JsonNode filterEndingFlags(SaveState st, JsonNode deltas, String evidence) {
        JsonNode flags = deltas.path("flags");
        if (flags == null || !flags.isObject() || flags.isEmpty()) return flags;
        List<String> trueKeys = new ArrayList<>();
        flags.fields().forEachRemaining(e -> {
            JsonNode v = e.getValue();
            boolean truthy = v.isBoolean() ? v.asBoolean() : "true".equalsIgnoreCase(v.asText());
            if (truthy) trueKeys.add(e.getKey());
        });
        if (trueKeys.isEmpty()) return flags;
        String arcId = SaveStateData.of(st).activeArc();
        Set<String> supported = endingResolver.supportedFlags(arcId, trueKeys, evidence);
        List<String> rejected = trueKeys.stream().filter(k -> !supported.contains(k)).toList();
        if (rejected.isEmpty()) return flags;
        log.warn(PromptLabels.get("turn_pipeline.044"), rejected);
        ObjectNode filtered = ((ObjectNode) flags).deepCopy();
        for (String key : rejected) filtered.remove(key);
        return filtered;
    }

    /** 记录玩家到达的地区及其全部上级地区（地区图鉴只展示已探索部分） */
    public void recordVisitedRegion(SaveState st, Actor region, List<Actor> allRegions) {
        if (st == null || region == null) return;
        SaveStateData data = SaveStateData.of(st);
        LinkedHashSet<String> visited = new LinkedHashSet<>(data.visitedRegions());
        visited.addAll(RegionHierarchy.lineageIds(region, RegionHierarchy.byId(allRegions)));
        data.visitedRegions(visited);
    }
}
