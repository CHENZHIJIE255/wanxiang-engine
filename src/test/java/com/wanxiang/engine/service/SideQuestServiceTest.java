package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.shared.Control;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.read.DefaultActorReader;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SideQuestServiceTest {

    private final ObjectMapper om = new ObjectMapper();

    private ActorReader reader(ActorStore repo, Actor... actors) {
        List<Actor> all = List.of(actors);
        when(repo.findAll()).thenReturn(all);
        when(repo.findByKind(ActorKind.INDIVIDUAL)).thenReturn(all);
        when(repo.findById(anyString())).thenAnswer(inv -> all.stream()
                .filter(a -> a.getId().equals(inv.getArgument(0))).findFirst());
        when(repo.findByName(anyString())).thenAnswer(inv -> all.stream()
                .filter(a -> a.getName().equals(inv.getArgument(0))).findFirst());
        return new DefaultActorReader(repo);
    }

    private SaveState save() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("activeArc", "a1");
        data.put("turnNo", 0);
        data.put("flags", new LinkedHashMap<String, Object>());
        data.put("inventory", new ArrayList<>(List.of(new LinkedHashMap<>(Map.of("name", "场部签章条子", "count", 1)))));
        data.put("npcStatus", new LinkedHashMap<String, Object>());
        return SaveState.builder().slot("slot1").day(1).hour(8).minute(0)
                .locationId("r_munich").playerId("c_hero").data(data).build();
    }

    @Test
    void sideQuestIsEngineValidatedCompletedAndAppliesEffects() throws Exception {
        Actor npc = Actor.builder().id("c_npc").name("Maier").kind(ActorKind.INDIVIDUAL).control(Control.AI).data(new HashMap<>()).build();
        ActorStore repo = mock(ActorStore.class);
        when(repo.findByKind(ActorKind.REGION)).thenReturn(List.of(Actor.builder().id("r_munich").name("Munich").kind(ActorKind.REGION).data(new HashMap<>()).build()));
        ActorReader actorReader = reader(repo, npc);
        SideQuestService svc = new SideQuestService(actorReader, new SideQuestConditionEvaluator(actorReader));
        SaveState st = save();

        JsonNode deltas = om.readTree("""
                {"side_quests":[{
                  "title":"查车厢号","giver":"Maier","goal":"拿到邮车车厢号",
                  "steps":["出示签章条子","翻查登记簿"],
                  "completion":{"type":"flag","value":"ledger_read"},
                  "successResult":"拿到车厢号","failureResult":"邮车发车，线索中断",
                  "deadlineHours":2,"successFlags":{"got_car_number":true},
                  "successItems":[{"name":"车厢号纸条","count":1}]
                }]}
                """);
        svc.processTurn(st, deltas, om.readTree("[]"), "");
        Map<?, ?> quests = (Map<?, ?>) st.getData().get("sideQuests");
        assertEquals(1, quests.size());
        Map<?, ?> q = (Map<?, ?>) quests.values().iterator().next();
        assertEquals("active", q.get("status"));
        assertTrue(String.valueOf(q.get("id")).startsWith("sq_"));
        assertNotNull(q.get("deadlineTotalMinutes"));
        String ctx = svc.contextBlock(st);
        assertTrue(ctx.contains("查车厢号"), ctx);
        assertTrue(ctx.contains("flag：ledger_read"), ctx);

        // engine marks completion only when condition actually holds
        SaveStateData stateData = SaveStateData.of(st);
        Map<String, Object> flags = new LinkedHashMap<>(stateData.flags());
        flags.put("ledger_read", true);
        stateData.flags(flags);
        svc.processTurn(st, om.readTree("{}"), om.readTree("[]"), "");
        q = (Map<?, ?>) ((Map<?, ?>) st.getData().get("sideQuests")).values().iterator().next();
        assertEquals("completed", q.get("status"));
        assertEquals("拿到车厢号", q.get("result"));
        assertEquals(true, SaveStateData.of(st).flags().get("got_car_number"));
        List<Map<String, Object>> inv = SaveStateData.of(st).inventory();
        assertTrue(inv.stream().anyMatch(i -> "车厢号纸条".equals(i.get("name")) && StateData.num(i.get("count"), 0) == 1));

        List<Map<String, Object>> pub = svc.publicQuests(st);
        assertEquals(1, pub.size());
        assertEquals("completed", pub.get(0).get("status"));
        assertFalse(pub.get(0).containsKey("completion"));
    }

    @Test
    void invalidQuestsAndDuplicateGatesAreRejectedAndGateOpensOnce() throws Exception {
        Actor npc = Actor.builder().id("c_npc").name("Maier").kind(ActorKind.INDIVIDUAL).control(Control.AI).data(new HashMap<>()).build();
        ActorStore repo = mock(ActorStore.class);
        when(repo.findByKind(ActorKind.REGION)).thenReturn(List.of(Actor.builder().id("r_munich").name("Munich").kind(ActorKind.REGION).data(new HashMap<>()).build()));
        ActorReader actorReader = reader(repo, npc);
        SideQuestService svc = new SideQuestService(actorReader, new SideQuestConditionEvaluator(actorReader));
        SaveState st = save();

        // missing goal -> ignored
        svc.processTurn(st, om.readTree("""
                {"side_quests":[{"title":"Bad","giver":"Maier","goal":"","steps":["a"],
                 "completion":{"type":"flag","value":"x"},"successResult":"ok"}]}
                """), om.readTree("[]"), "");
        assertEquals(0, ((Map<?, ?>) st.getData().get("sideQuests")).size());

        // ungrounded item gate -> ignored
        svc.processTurn(st, om.readTree("""
                {"gates":[{"npc":"Maier","target":"车厢号","requirement":{"type":"item","value":"不存在的签字人姓名"}}]}
                """), om.readTree("[]"), "");
        assertEquals(0, ((Map<?, ?>) st.getData().get("gates")).size());

        // valid gate (item present in inventory) then duplicate rejected
        svc.processTurn(st, om.readTree("""
                {"gates":[{"npc":"Maier","target":"车厢号","requirement":{"type":"item","value":"场部签章条子"}}]}
                """), om.readTree("[]"), "");
        Map<?, ?> gates = (Map<?, ?>) st.getData().get("gates");
        assertEquals(1, gates.size());
        Map<?, ?> gate = (Map<?, ?>) gates.values().iterator().next();
        assertEquals("open", gate.get("status"), "item condition already satisfied should open immediately");
        svc.processTurn(st, om.readTree("""
                {"gates":[{"npc":"Maier","target":"车厢号","requirement":{"type":"flag","value":"anything"}}]}
                """), om.readTree("[]"), "");
        assertEquals(1, ((Map<?, ?>) st.getData().get("gates")).size(), "duplicate npc+target gate must be rejected");
        String ctx = svc.contextBlock(st);
        assertTrue(ctx.contains("[open] Maier → 车厢号"), ctx);
        assertTrue(ctx.contains("必须放行"), ctx);

        // deadline failure
        st.setHour(12);
        svc.processTurn(st, om.readTree("""
                {"side_quests":[{"title":"限时任务","giver":"Maier","goal":"g","steps":["s"],
                 "completion":{"type":"flag","value":"never"},"successResult":"done","failureResult":"timeout","deadlineHours":1}]}
                """), om.readTree("[]"), "");
        Map<?, ?> quests = (Map<?, ?>) st.getData().get("sideQuests");
        assertEquals(1, quests.size());
        assertEquals("active", ((Map<?, ?>) quests.values().iterator().next()).get("status"));
        st.setHour(14);
        svc.processTurn(st, om.readTree("{}"), om.readTree("[]"), "");
        Map<?, ?> q2 = (Map<?, ?>) ((Map<?, ?>) st.getData().get("sideQuests")).values().iterator().next();
        assertEquals("failed", q2.get("status"));
        assertEquals("timeout", q2.get("result"));
    }
}
