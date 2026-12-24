package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.shared.Control;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.DefaultActorReader;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StallGuardServiceTest {

    private final ObjectMapper om = new ObjectMapper();

    private SaveState save() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("activeArc", "a1");
        data.put("turnNo", 0);
        return SaveState.builder().slot("slot1").day(1).hour(8).minute(0)
                .locationId("loc").playerId("c_hero").data(data).build();
    }

    private ActorReader reader() {
        Actor hero = Actor.builder().id("c_hero").name("Hero").kind(ActorKind.INDIVIDUAL).control(Control.PLAYER).data(new LinkedHashMap<>()).build();
        Actor npc = Actor.builder().id("c_npc").name("Maier").kind(ActorKind.INDIVIDUAL).control(Control.AI).data(new LinkedHashMap<>()).build();
        ActorStore repo = mock(ActorStore.class);
        when(repo.findById("c_hero")).thenReturn(Optional.of(hero));
        when(repo.findById("c_npc")).thenReturn(Optional.of(npc));
        return new DefaultActorReader(repo);
    }

    private String refusalFacts(String actor) throws Exception {
        return "[{\"actor\":\"" + actor + "\",\"name\":\"Maier\",\"did\":\"stand in the way\","
                + "\"result\":\"He refused to hand over the ledger and did not open it.\",\"visible\":\"full\"},"
                + "{\"actor\":\"c_hero\",\"name\":\"Hero\",\"did\":\"ask again\",\"result\":\"still blocked\",\"visible\":\"full\"}]";
    }

    @Test
    void repeatedRefusalActivatesAntiStallDirective() throws Exception {
        StallGuardService svc = new StallGuardService(reader());
        SaveState st = save();
        String facts = refusalFacts("c_npc");
        svc.recordTurn(st, "请把登记簿翻开给我看", null, om.readTree(facts), om.readTree("{}"));
        assertFalse(svc.isActive(st));
        svc.recordTurn(st, "请把登记簿翻开给我看", null, om.readTree(facts), om.readTree("{}"));
        assertTrue(svc.isActive(st));
        String directive = svc.directive(st);
        assertTrue(directive.contains("ANTI-STALL"), directive);
        assertTrue(directive.contains("Maier"), directive);
        assertTrue(directive.contains("new_facts"), directive);
        assertTrue(svc.reviewDirective(st).contains("pass=false"), "review directive should require rejection");
    }

    @Test
    void differentInputAndProgressDeactivates() throws Exception {
        StallGuardService svc = new StallGuardService(reader());
        SaveState st = save();
        String facts = refusalFacts("c_npc");
        svc.recordTurn(st, "same action", null, om.readTree(facts), om.readTree("{}"));
        svc.recordTurn(st, "same action", null, om.readTree(facts), om.readTree("{}"));
        assertTrue(svc.isActive(st));
        svc.recordTurn(st, "go somewhere else and ask another person", null,
                om.readTree("[{\"actor\":\"c_hero\",\"did\":\"leave\",\"result\":\"new clue found\",\"visible\":\"full\"}]"),
                om.readTree("{}"));
        assertFalse(svc.isActive(st));
        assertTrue(svc.directive(st).isBlank());
    }
}
