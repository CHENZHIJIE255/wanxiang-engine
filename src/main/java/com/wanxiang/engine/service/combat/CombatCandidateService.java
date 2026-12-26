package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.combat.CombatCandidate;
import com.wanxiang.engine.domain.combat.CombatCandidates;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.ActorLocationService;
import com.wanxiang.engine.service.character.CharacterViewBuilder;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.turn.TurnPipeline;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 手动发起战斗候选：只返回玩家已知、同地区或当前在场且可行动的角色（用玩家可见称呼）。 */
@Service
@RequiredArgsConstructor
public class CombatCandidateService {

    private final SaveStateStore saveStateStore;
    private final ActorReader actorReader;
    private final CharacterViewBuilder viewBuilder;
    private final ActorLocationService actorLocationService;
    private final KnowledgeService knowledgeService;

    public CombatCandidates list() {
        SaveState st = saveStateStore.find(TurnPipeline.SLOT)
                .orElseThrow(() -> new IllegalStateException("No save found; start or import a scenario first"));
        String playerId = st.getPlayerId() == null ? "" : st.getPlayerId().trim();
        Set<String> onScene = viewBuilder.onSceneActorIds(st);
        String playerRegion = actorLocationService.currentPlayerRegionId(st);
        List<String> party = SaveStateData.of(st).party();
        Map<String, Object> npcStatus = SaveStateData.of(st).npcStatus();
        List<CombatCandidate> out = new ArrayList<>();
        for (ActorView actor : actorReader.allIndividuals()) {
            if (actor == null || !CombatEligibility.isActiveCombatant(st, actor)) continue;
            if (actor.remote() && !onScene.contains(actor.id())) continue;
            boolean isPlayer = actor.id().equals(playerId);
            boolean onSceneActor = onScene.contains(actor.id());
            boolean known = isPlayer || knowledgeService.knownToPlayerView(actor, st);
            String region = actorLocationService.effectiveRegionIdView(st, actor);
            boolean sameRegion = playerRegion.isBlank() || region.isBlank() || playerRegion.equals(region);
            if (!isPlayer && !onSceneActor && !(known && sameRegion)) continue;
            String displayName = isPlayer ? actor.name() : knowledgeService.displayNameForView(playerId, actor);
            if (displayName == null || displayName.isBlank()) displayName = actor.name();
            out.add(new CombatCandidate(actor.id(), displayName, isPlayer, onSceneActor, party.contains(actor.id())));
        }
        out.sort(Comparator.comparing((CombatCandidate c) -> !c.player())
                .thenComparing(c -> !c.onScene())
                .thenComparing(c -> !c.inParty())
                .thenComparing(CombatCandidate::name)
                .thenComparing(CombatCandidate::actorId));
        return new CombatCandidates(playerId, out);
    }
}
