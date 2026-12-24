package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.shared.Control;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.character.CharacterAgentSelector;
import com.wanxiang.engine.service.character.CharacterGoalService;
import com.wanxiang.engine.service.character.CharacterViewBuilder;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.read.DefaultActorReader;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CharacterAgentSelectorRegionTest {

    private final ObjectMapper om = new ObjectMapper();

    @Test
    void excludesActorsFromOtherRegionsUnlessParty() throws Exception {
        Actor hero = Actor.builder().id("c_hero").name("Hero").kind(ActorKind.INDIVIDUAL).control(Control.PLAYER).data(new HashMap<>()).build();
        Actor local = Actor.builder().id("c_local").name("Local").kind(ActorKind.INDIVIDUAL).control(Control.AI)
                .data(new HashMap<>(Map.of("known", true))).build();
        Actor far = Actor.builder().id("c_far").name("Far").kind(ActorKind.INDIVIDUAL).control(Control.AI)
                .data(new HashMap<>(Map.of("known", true))).build();
        ActorStore repo = mock(ActorStore.class);
        when(repo.findById(anyString())).thenAnswer(inv -> {
            String id = inv.getArgument(0);
            if ("c_hero".equals(id)) return java.util.Optional.of(hero);
            if ("c_local".equals(id)) return java.util.Optional.of(local);
            if ("c_far".equals(id)) return java.util.Optional.of(far);
            return java.util.Optional.empty();
        });
        CharacterViewBuilder viewBuilder = mock(CharacterViewBuilder.class);
        when(viewBuilder.isRemoteActorView(any())).thenReturn(false);
        KnowledgeService knowledge = mock(KnowledgeService.class);
        when(knowledge.knownToPlayerView(any(), any())).thenReturn(true);
        ActorLocationService locations = mock(ActorLocationService.class);
        when(locations.currentPlayerRegionId(any())).thenReturn("r_local");
        when(locations.effectiveRegionIdView(any(), any())).thenAnswer(inv -> {
            ActorView a = inv.getArgument(1);
            if (a != null && "c_local".equals(a.id())) return "r_local";
            if (a != null && "c_far".equals(a.id())) return "r_far";
            return "";
        });
        CharacterGoalService goals = mock(CharacterGoalService.class);
        when(goals.pendingProposalTargetIds(any())).thenReturn(java.util.Set.of());
        when(goals.recentProposalSenderIds(any(), any())).thenReturn(java.util.Set.of());
        PrivateMessageService privateMessages = mock(PrivateMessageService.class);
        when(privateMessages.pendingTargetIds(any())).thenReturn(java.util.Set.of());
        CharacterAgentSelector selector = new CharacterAgentSelector(new DefaultActorReader(repo), viewBuilder, knowledge, locations, goals, privateMessages);
        ReflectionTestUtils.setField(selector, "agentEnabled", true);
        ReflectionTestUtils.setField(selector, "maxActors", 3);
        SaveState st = SaveState.builder().slot("slot1").day(1).hour(8).minute(0).locationId("r_local")
                .playerId("c_hero").data(new LinkedHashMap<>(Map.of("turnNo", 0, "party", List.of()))).build();
        List<String> chosen = selector.selectActors(st, om.readTree("{\"character_agents\":[\"c_local\",\"c_far\"]}"), null, "");
        assertEquals(List.of("c_local"), chosen);
    }

    @Test
    void prioritizesRecentProposalSenderForPlayer() throws Exception {
        Actor hero = Actor.builder().id("c_hero").name("Hero").kind(ActorKind.INDIVIDUAL).control(Control.PLAYER).data(new HashMap<>()).build();
        Actor sender = Actor.builder().id("c_sender").name("Sender").kind(ActorKind.INDIVIDUAL).control(Control.AI)
                .data(new HashMap<>(Map.of("known", true))).build();
        ActorStore repo = mock(ActorStore.class);
        when(repo.findById(anyString())).thenAnswer(inv -> {
            String id = inv.getArgument(0);
            if ("c_hero".equals(id)) return java.util.Optional.of(hero);
            if ("c_sender".equals(id)) return java.util.Optional.of(sender);
            return java.util.Optional.empty();
        });
        CharacterViewBuilder viewBuilder = mock(CharacterViewBuilder.class);
        when(viewBuilder.isRemoteActorView(any())).thenReturn(false);
        KnowledgeService knowledge = mock(KnowledgeService.class);
        ActorLocationService locations = mock(ActorLocationService.class);
        when(locations.currentPlayerRegionId(any())).thenReturn("r_local");
        when(locations.effectiveRegionIdView(any(), any())).thenReturn("r_local");
        CharacterGoalService goals = mock(CharacterGoalService.class);
        when(goals.pendingProposalTargetIds(any())).thenReturn(java.util.Set.of());
        when(goals.recentProposalSenderIds(any(), any())).thenReturn(java.util.Set.of("c_sender"));
        PrivateMessageService privateMessages = mock(PrivateMessageService.class);
        when(privateMessages.pendingTargetIds(any())).thenReturn(java.util.Set.of());
        CharacterAgentSelector selector = new CharacterAgentSelector(new DefaultActorReader(repo), viewBuilder, knowledge, locations, goals, privateMessages);
        ReflectionTestUtils.setField(selector, "agentEnabled", true);
        ReflectionTestUtils.setField(selector, "maxActors", 3);
        SaveState st = SaveState.builder().slot("slot1").day(1).hour(8).minute(0).locationId("r_local")
                .playerId("c_hero").data(new LinkedHashMap<>(Map.of("turnNo", 0, "party", List.of()))).build();
        List<String> chosen = selector.selectActors(st, om.readTree("{}"), null, "");
        assertEquals(List.of("c_sender"), chosen);
    }

    @Test
    void selectsPendingPrivateMessageRecipientEvenIfRemoteOrAway() throws Exception {
        Actor hero = Actor.builder().id("c_hero").name("Hero").kind(ActorKind.INDIVIDUAL).control(Control.PLAYER).data(new HashMap<>()).build();
        Actor remote = Actor.builder().id("c_remote").name("Remote").kind(ActorKind.INDIVIDUAL).control(Control.AI)
                .data(new HashMap<>(Map.of("known", true, "remote", true))).build();
        ActorStore repo = mock(ActorStore.class);
        when(repo.findById(anyString())).thenAnswer(inv -> {
            String id = inv.getArgument(0);
            if ("c_hero".equals(id)) return java.util.Optional.of(hero);
            if ("c_remote".equals(id)) return java.util.Optional.of(remote);
            return java.util.Optional.empty();
        });
        CharacterViewBuilder viewBuilder = mock(CharacterViewBuilder.class);
        when(viewBuilder.isRemoteActorView(any())).thenReturn(true);
        KnowledgeService knowledge = mock(KnowledgeService.class);
        ActorLocationService locations = mock(ActorLocationService.class);
        when(locations.currentPlayerRegionId(any())).thenReturn("r_local");
        when(locations.effectiveRegionIdView(any(), any())).thenReturn("r_far");
        CharacterGoalService goals = mock(CharacterGoalService.class);
        when(goals.pendingProposalTargetIds(any())).thenReturn(java.util.Set.of());
        when(goals.recentProposalSenderIds(any(), any())).thenReturn(java.util.Set.of());
        PrivateMessageService privateMessages = mock(PrivateMessageService.class);
        when(privateMessages.pendingTargetIds(any())).thenReturn(java.util.Set.of("c_remote"));
        CharacterAgentSelector selector = new CharacterAgentSelector(new DefaultActorReader(repo), viewBuilder, knowledge, locations, goals, privateMessages);
        ReflectionTestUtils.setField(selector, "agentEnabled", true);
        ReflectionTestUtils.setField(selector, "maxActors", 3);
        SaveState st = SaveState.builder().slot("slot1").day(1).hour(8).minute(0).locationId("r_local")
                .playerId("c_hero").data(new LinkedHashMap<>(Map.of("turnNo", 0, "party", List.of()))).build();
        List<String> chosen = selector.selectActors(st, om.readTree("{}"), null, "");
        assertEquals(List.of("c_remote"), chosen);
    }
}
