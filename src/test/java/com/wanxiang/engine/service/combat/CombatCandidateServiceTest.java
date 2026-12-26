package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.actor.ActorCombatProfile;
import com.wanxiang.engine.domain.combat.CombatCandidate;
import com.wanxiang.engine.domain.combat.CombatCandidates;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.shared.Control;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.ActorLocationService;
import com.wanxiang.engine.service.character.CharacterViewBuilder;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.DefaultActorReader;
import com.wanxiang.engine.service.state.ActorData;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.turn.TurnPipeline;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CombatCandidateServiceTest {

    private static Actor actor(String id, String name, Control control) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("stats", Map.of("hp", 10));
        return Actor.builder().id(id).name(name).kind(ActorKind.INDIVIDUAL).control(control).data(data).build();
    }

    @Test
    void listsActiveOnSceneOrAtPlayerLocationCandidatesWithPublicDisplayNames() {
        Actor hero = actor("c_hero", "沈砚", Control.PLAYER);
        Actor ally = actor("c_ally", "阿岚", Control.AI);
        Actor sameRegionFar = actor("c_local", "同地区远处线人", Control.AI);
        Actor farKnown = actor("c_far", "远方线人", Control.AI);
        Actor blankRegionKnown = actor("c_blank_region", "未知地区熟人", Control.AI);
        Actor nearbyHidden = actor("c_meet", "赤鸦", Control.AI);
        Actor hidden = actor("c_hidden", "隐藏敌人", Control.AI);
        Actor downed = actor("c_down", "倒地者", Control.AI);
        ActorData.of(downed).combatProfile(new ActorCombatProfile(0, 10, List.of()));
        Actor dead = actor("c_dead", "死者", Control.AI);
        List<Actor> all = List.of(hero, ally, sameRegionFar, farKnown, blankRegionKnown, nearbyHidden, hidden, downed, dead);
        ActorStore store = mock(ActorStore.class);
        when(store.findById(anyString())).thenAnswer(inv -> all.stream()
                .filter(a -> a.getId().equals(inv.getArgument(0))).findFirst());
        when(store.findByName(anyString())).thenAnswer(inv -> all.stream()
                .filter(a -> a.getName().equals(inv.getArgument(0))).findFirst());
        when(store.findAll()).thenReturn(all);
        when(store.findByKind(ActorKind.INDIVIDUAL)).thenReturn(all);
        ActorReader actorReader = new DefaultActorReader(store);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("turnNo", 0);
        data.put("party", List.of("c_ally"));
        data.put("npcStatus", Map.of("死者", "dead"));
        data.put("location", "Home Square");
        data.put("actorLocations", Map.of("c_meet", Map.of("location", "Home Square")));
        SaveState state = SaveState.builder().slot(TurnPipeline.SLOT).day(1).hour(8).minute(0)
                .locationId("r_home").playerId("c_hero").data(data).build();
        SaveStateStore saveStateStore = mock(SaveStateStore.class);
        when(saveStateStore.find(TurnPipeline.SLOT)).thenReturn(Optional.of(state));
        CharacterViewBuilder viewBuilder = mock(CharacterViewBuilder.class);
        when(viewBuilder.onSceneActorIds(any())).thenReturn(Set.of("c_hero", "c_ally"));
        ActorLocationService locations = mock(ActorLocationService.class);
        when(locations.isAtPlayerLocation(any(), anyString())).thenAnswer(inv ->
                "c_meet".equals(inv.getArgument(1)));
        KnowledgeService knowledge = mock(KnowledgeService.class);
        when(knowledge.displayNameForView(anyString(), any())).thenAnswer(inv -> {
            com.wanxiang.engine.service.read.ActorView av = inv.getArgument(1);
            if ("c_ally".equals(av.id())) return "老周";
            if ("c_meet".equals(av.id())) return "红围巾女人";
            return av.name();
        });

        CombatCandidateService service = new CombatCandidateService(
                saveStateStore, actorReader, viewBuilder, locations, knowledge);
        CombatCandidates result = service.list();
        assertEquals("c_hero", result.playerId());
        List<String> ids = result.candidates().stream().map(CombatCandidate::actorId).toList();
        assertEquals(List.of("c_hero", "c_ally", "c_meet"), ids,
                "只返回可行动的玩家/在场/与主角同具体地点的角色，排除同地区远处/未知/倒地/死亡");

        CombatCandidate playerRow = result.candidates().get(0);
        assertTrue(playerRow.player());
        assertTrue(playerRow.onScene());
        CombatCandidate allyRow = result.candidates().get(1);
        assertEquals("老周", allyRow.name(), "其他角色使用玩家可见称呼");
        assertTrue(allyRow.inParty());
        CombatCandidate metRow = result.candidates().get(2);
        assertEquals("红围巾女人", metRow.name(), "同地点的未识破角色只显示公开/模糊称呼，不泄露真名");
        assertTrue(metRow.onScene(), "运行时位置与主角相同应视为在场");
        assertFalse(metRow.inParty());
        assertFalse(metRow.player());
    }
}
