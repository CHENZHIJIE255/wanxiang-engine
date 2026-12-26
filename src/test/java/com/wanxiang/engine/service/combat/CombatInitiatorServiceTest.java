package com.wanxiang.engine.service.combat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.actor.ActorCombatProfile;
import com.wanxiang.engine.domain.agent.AgentContribution;
import com.wanxiang.engine.domain.combat.CombatStartProposal;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.shared.Control;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.character.AgentResponseParser;
import com.wanxiang.engine.service.character.CharacterViewBuilder;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.DefaultActorReader;
import com.wanxiang.engine.service.state.ActorData;
import com.wanxiang.engine.service.store.ActorStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CombatInitiatorServiceTest {

    private final ObjectMapper om = new ObjectMapper();
    private Actor hero;
    private Actor enemy;
    private Actor ally;
    private Actor enemyAlly;
    private Actor targetAlly;
    private Actor downed;
    private Actor offline;
    private ActorReader actorReader;
    private CharacterViewBuilder viewBuilder;
    private SaveState state;
    private CombatInitiatorService service;

    private static Actor actor(String id, String name, Control control, String... extra) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("stats", Map.of("hp", 10));
        return Actor.builder().id(id).name(name).kind(ActorKind.INDIVIDUAL).control(control).data(data).build();
    }

    @BeforeEach
    void setUp() {
        hero = actor("c_hero", "沈砚", Control.PLAYER);
        enemy = actor("c_enemy", "敌人", Control.AI);
        ally = actor("c_ally", "阿岚", Control.AI);
        enemyAlly = actor("c_enemy_ally", "敌人同伴", Control.AI);
        targetAlly = actor("c_target_ally", "敌方援军", Control.AI);
        downed = actor("c_downed", "倒地者", Control.AI);
        ActorData.of(downed).combatProfile(new ActorCombatProfile(0, 10, List.of()));
        offline = actor("c_offline", "远处的人", Control.AI);

        List<Actor> all = List.of(hero, enemy, ally, enemyAlly, targetAlly, downed, offline);
        ActorStore store = mock(ActorStore.class);
        when(store.findById(anyString())).thenAnswer(inv -> all.stream()
                .filter(a -> a.getId().equals(inv.getArgument(0))).findFirst());
        when(store.findByName(anyString())).thenAnswer(inv -> all.stream()
                .filter(a -> a.getName().equals(inv.getArgument(0))).findFirst());
        when(store.findAll()).thenReturn(all);
        actorReader = new DefaultActorReader(store);

        viewBuilder = mock(CharacterViewBuilder.class);
        when(viewBuilder.onSceneActorIds(org.mockito.ArgumentMatchers.any())).thenReturn(
                Set.of(hero.getId(), enemy.getId(), ally.getId(), enemyAlly.getId(),
                        targetAlly.getId(), downed.getId()));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("turnNo", 0);
        data.put("npcStatus", new LinkedHashMap<>());
        state = SaveState.builder().slot("slot1").day(1).hour(8).minute(0)
                .locationId("r_home").playerId(hero.getId()).data(data).build();
        service = new CombatInitiatorService(actorReader, viewBuilder);
    }

    @Test
    void parsesPlayerCombatStartFromFactsAndFiltersIllegalTargets() throws Exception {
        String raw = """
                {"facts":[{"actor":"c_hero","name":"沈砚","did":"拔枪","result":"瞄准敌人","visible":"full",
                  "perceived_by":["c_hero","c_enemy","c_ally"]}],
                 "deltas":{"combat_start":{
                   "targets":["敌人","c_hero","c_downed","c_missing","c_offline"],
                   "initiatorAllyIds":["阿岚"],
                   "targetAllyIds":["c_target_ally"],
                   "reason":"对方拔刀"}}}
                """;
        Optional<CombatStartProposal> proposal = service.fromFactOut(state, om.readTree(raw));
        assertTrue(proposal.isPresent());
        CombatStartProposal p = proposal.get();
        assertEquals("c_hero", p.initiatorId());
        assertEquals(List.of("c_enemy"), p.targetIds(), "只保留在场/可感知且未失能的目标");
        assertEquals(List.of("c_ally"), p.initiatorAllyIds());
        assertEquals(List.of("c_target_ally"), p.targetAllyIds());
        assertEquals("对方拔刀", p.reason());

        Optional<CombatStartProposal> none = service.fromFactOut(state, om.readTree("""
                {"facts":[],"deltas":{"combat_start":{"targets":["c_downed","c_offline"]}}}
                """));
        assertTrue(none.isEmpty(), "没有合法目标时不启动战斗");
        assertTrue(service.fromFactOut(state, om.readTree("{\"facts\":[]}")).isEmpty());
    }

    @Test
    void parsesCharacterAgentCombatInitiationsAndResolvesTargets() throws Exception {
        AgentResponseParser parser = new AgentResponseParser(om, actorReader);
        AgentContribution contribution = parser.parse(enemy, """
                {"actor":"c_enemy","speech":"","action":"扑向沈砚",
                 "combat_initiations":[{
                   "targets":["沈砚"],"initiatorAllyIds":["敌人同伴"],"targetAllyIds":[],
                   "reason":"先发制人"}]}
                """);
        assertNotNull(contribution);
        assertEquals(1, contribution.combatInitiations().size());
        assertTrue(contribution.combatInitiations().get(0).targets().contains("沈砚"));

        Optional<CombatStartProposal> proposal = service.fromContributions(
                state, List.of(contribution), om.readTree("[]"));
        assertTrue(proposal.isPresent());
        CombatStartProposal p = proposal.get();
        assertEquals("c_enemy", p.initiatorId());
        assertEquals(List.of("c_hero"), p.targetIds());
        assertEquals(List.of("c_enemy_ally"), p.initiatorAllyIds());
        assertEquals("先发制人", p.reason());

        AgentContribution empty = parser.parse(enemy, "{\"actor\":\"c_enemy\",\"speech\":\"hello\"}");
        assertTrue(service.fromContributions(state, List.of(empty), om.readTree("[]")).isEmpty());
    }
}
