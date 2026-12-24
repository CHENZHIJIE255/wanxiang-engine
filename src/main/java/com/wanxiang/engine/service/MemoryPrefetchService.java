package com.wanxiang.engine.service;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.shared.Control;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.character.CharacterAgentSelector;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.character.CharacterGoalService;
import com.wanxiang.engine.service.character.CharacterMemorySlice;
import com.wanxiang.engine.service.character.CharacterMemoryViewBuilder;
import com.wanxiang.engine.service.character.CharacterViewBuilder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 记忆预取：在事实层 LLM 调用期间，根据上一回合事实层角色、待回应提议/私聊、在场队友和玩家输入，
 * 提前为最多几个候选角色准备轻量记忆切片。实际选角仍由当回合事实层与 CharacterAgentSelector 决定；
 * 预取未命中的角色由 resolve() 按需现取，不增加 LLM 调用批次。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemoryPrefetchService {

    private static final int MAX_PREFETCH_ACTORS = 6;

    private final ActorReader actorReader;
    private final CharacterViewBuilder viewBuilder;
    private final CharacterMemoryViewBuilder memoryViewBuilder;
    private final CharacterGoalService characterGoalService;
    private final PrivateMessageService privateMessageService;
    private final ActorMentionResolver mentionMatcher;

    public record PrefetchPlan(String query, Map<String, CharacterMemorySlice> slices) {
        public static final PrefetchPlan EMPTY = new PrefetchPlan("", Map.of());
    }

    /** 启动预取：只读状态，不修改存档。 */
    public PrefetchPlan prefetch(SaveState st, String playerInput) {
        if (st == null) return PrefetchPlan.EMPTY;
        String query = memoryViewBuilder.buildQuery(st, playerInput);
        Set<String> ids = candidateActorIds(st, playerInput);
        List<ActorView> mentioned = mentionedActors(st, playerInput);
        Map<String, CharacterMemorySlice> slices = new LinkedHashMap<>();
        for (String id : ids) {
            ActorView actor = actorReader.find(id).orElse(null);
            if (actor == null || actor.kind() != ActorKind.INDIVIDUAL || actor.control() == Control.PLAYER) continue;
            try {
                ActorView subject = mentionMatcher.firstMentionedView(playerInput, mentioned, id);
                slices.put(id, memoryViewBuilder.buildMemorySliceView(st, actor, query,
                        subject == null ? null : subject.id()));
            } catch (Exception e) {
                log.warn("记忆预取失败（{}）：{}", actor.name(), e.getMessage());
            }
        }
        return new PrefetchPlan(query, Map.copyOf(slices));
    }

    /** 命中预取切片直接复用；预测漏掉的角色按需读取数据库，保持同一筛选/上限策略。 */
    public CharacterMemorySlice resolve(PrefetchPlan plan, SaveState st, Actor actor, String playerInput) {
        if (actor == null) return CharacterMemorySlice.EMPTY;
        if (plan != null && plan.slices().containsKey(actor.getId())) return plan.slices().get(actor.getId());
        String query = plan != null && plan.query() != null ? plan.query() : playerInput;
        ActorView subject = mentionMatcher.firstMentionedView(playerInput, mentionedActors(st, playerInput), actor.getId());
        return memoryViewBuilder.buildMemorySlice(st, actor, query, subject == null ? null : subject.id());
    }

    public Set<String> candidateActorIds(SaveState st, String playerInput) {
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        String playerId = st.getPlayerId() == null ? "" : st.getPlayerId();

        for (String targetId : characterGoalService.pendingProposalTargetIds(st)) addCandidate(st, ids, targetId);
        for (String targetId : privateMessageService.pendingTargetIds(st)) addCandidate(st, ids, targetId);
        if (!playerId.isBlank()) {
            for (String senderId : characterGoalService.recentProposalSenderIds(st, playerId)) addCandidate(st, ids, senderId);
        }
        addLastFactActors(st, ids);
        for (String onSceneId : viewBuilder.onSceneActorIds(st)) addCandidate(st, ids, onSceneId);
        for (ActorView mentioned : mentionedActors(st, playerInput)) addCandidate(st, ids, mentioned.id());
        List<String> limited = new ArrayList<>();
        for (String id : ids) {
            if (limited.size() >= MAX_PREFETCH_ACTORS) break;
            limited.add(id);
        }
        return new LinkedHashSet<>(limited);
    }

    private void addLastFactActors(SaveState st, LinkedHashSet<String> ids) {
        for (Map<String, Object> f : SaveStateData.of(st).lastFacts()) {
            addCandidate(st, ids, f.get("actor") == null ? "" : String.valueOf(f.get("actor")));
            if (f.get("perceived_by") instanceof List<?> perceived) {
                for (Object p : perceived) addCandidate(st, ids, p == null ? "" : String.valueOf(p));
            }
        }
    }

    private void addCandidate(SaveState st, LinkedHashSet<String> ids, String raw) {
        if (raw == null || raw.isBlank()) return;
        ActorView a = actorReader.find(raw.trim()).orElse(null);
        if (a == null) return;
        if (a.kind() != ActorKind.INDIVIDUAL || a.control() == Control.PLAYER) return;
        if (a.id().equals(st.getPlayerId())) return;
        Object stv = SaveStateData.of(st).npcStatus().get(a.name());
        if ("captured".equals(stv) || "dead".equals(stv) || "left".equals(stv)) return;
        ids.add(a.id());
    }

    /** 玩家输入提到的非玩家 AI 角色（按输入出现位置排序，用于识别“向 A 问 B”的专项记忆目标）。 */
    public List<ActorView> mentionedActors(SaveState st, String input) {
        if (st == null || input == null || input.isBlank()) return List.of();
        List<ActorView> candidates = new ArrayList<>();
        for (ActorView a : actorReader.allIndividuals()) {
            if (a.kind() != ActorKind.INDIVIDUAL || a.control() == Control.PLAYER) continue;
            if (a.id().equals(st.getPlayerId())) continue;
            candidates.add(a);
        }
        return mentionMatcher.mentionedActorsView(input, candidates);
    }

}
