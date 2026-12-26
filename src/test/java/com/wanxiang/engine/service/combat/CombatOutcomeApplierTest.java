package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.combat.CombatLogEntry;
import com.wanxiang.engine.domain.combat.CombatLogKind;
import com.wanxiang.engine.domain.combat.CombatOutcome;
import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.domain.combat.CombatVitals;
import com.wanxiang.engine.domain.combat.CombatantState;
import com.wanxiang.engine.domain.event.Event;
import com.wanxiang.engine.domain.event.EventActor;
import com.wanxiang.engine.domain.event.Memory;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.IdGen;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.store.EventStore;
import com.wanxiang.engine.service.store.MemoryStore;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CombatOutcomeApplierTest {

    @Test
    void writesSharedEventActorsAndMemoriesInCommitTransaction() {
        EventStore eventStore = mock(EventStore.class);
        MemoryStore memoryStore = mock(MemoryStore.class);
        IdGen idGen = mock(IdGen.class);
        when(idGen.next("e")).thenReturn("e_combat01");
        when(idGen.next("m")).thenReturn("m_combat01", "m_combat02");

        SaveState state = SaveState.builder().slot("slot1").day(2).hour(9).minute(30)
                .locationId("r_home").playerId("c_hero").data(new LinkedHashMap<>()).build();
        CombatState finalState = new CombatState("enc_1", 3, List.of("c_hero", "c_enemy"), 0,
                List.of(
                        new CombatantState("c_hero", "沈砚", "allies", 6, 10, List.of()),
                        new CombatantState("c_enemy", "敌人", "enemies", 0, 8, List.of())),
                15, 4L, List.of(
                new CombatLogEntry(3, CombatLogKind.DAMAGE, "c_hero", "c_enemy", 4, ""),
                new CombatLogEntry(3, CombatLogKind.DAMAGE, "c_enemy", "c_hero", 2, "")));
        CombatOutcome outcome = new CombatOutcome("enc_1", "allies", List.of("allies"), List.of("enemies"),
                List.of("c_hero"), List.of("c_enemy"), 3, 15, 4L);

        Event event = new CombatOutcomeApplier(eventStore, memoryStore, idGen)
                .apply(state, outcome, finalState, 5);

        assertEquals("e_combat01", event.getId());
        assertEquals(2, event.getDay());
        assertEquals(9, event.getHour());
        assertEquals(30, event.getMinute());
        assertEquals(5, event.getTurnNo());
        assertTrue(event.getSummary().contains("enc_1"));
        assertTrue(event.getSummary().contains("allies"));
        verify(eventStore).save(event);

        ArgumentCaptor<EventActor> actorCaptor = ArgumentCaptor.forClass(EventActor.class);
        verify(eventStore, times(2)).saveEventActor(actorCaptor.capture());
        assertEquals(List.of("c_hero", "c_enemy"),
                actorCaptor.getAllValues().stream().map(EventActor::getActorId).toList());
        assertTrue(actorCaptor.getAllValues().stream().allMatch(a -> "e_combat01".equals(a.getEventId())));

        ArgumentCaptor<Memory> memoryCaptor = ArgumentCaptor.forClass(Memory.class);
        verify(memoryStore, times(2)).save(memoryCaptor.capture());
        List<Memory> memories = memoryCaptor.getAllValues();
        assertEquals(List.of("c_hero", "c_enemy"), memories.stream().map(Memory::getActorId).toList());
        assertTrue(memories.stream().allMatch(m -> "e_combat01".equals(m.getEventId())
                && "combat".equals(m.getKind()) && Integer.valueOf(5).equals(m.getTurnNo())
                && m.isImportant() && m.getSalience() == 0.75));
        Memory heroMemory = memories.get(0);
        assertTrue(heroMemory.getNote().contains("战斗胜利"), heroMemory.getNote());
        assertTrue(heroMemory.getNote().contains("6/10"), heroMemory.getNote());
        assertTrue(heroMemory.getNote().contains("敌人"), heroMemory.getNote());
        assertTrue(heroMemory.getNote().contains("你造成 4 点伤害，承受 2 点伤害"), heroMemory.getNote());
        assertEquals("胜利", heroMemory.getEmotion());
        assertEquals(",c_enemy,", heroMemory.getSubjectIds());
        assertTrue(heroMemory.getKeywords().contains("enc_1") && heroMemory.getKeywords().contains("combat"));
        Memory enemyMemory = memories.get(1);
        assertTrue(enemyMemory.getNote().contains("战斗失利"), enemyMemory.getNote());
        assertTrue(enemyMemory.getNote().contains("你造成 2 点伤害，承受 4 点伤害"), enemyMemory.getNote());
        assertEquals("失利", enemyMemory.getEmotion());
        assertEquals(",c_hero,", enemyMemory.getSubjectIds());

        SaveStateData data = SaveStateData.of(state);
        assertEquals(event.getSummary(), data.lastNarration());
        assertTrue(data.lastTurnOptions().isEmpty());
        assertEquals(1, data.recentTurnEntries().size());
        com.wanxiang.engine.domain.state.RecentTurn turn = data.recentTurnEntries().get(0);
        assertEquals(5, turn.turnNo());
        assertEquals(event.getSummary(), turn.narration());
        assertEquals(2, turn.day());
        assertEquals(9, turn.hour());
        assertEquals(30, turn.minute());
        assertTrue(turn.options().isEmpty());
        assertEquals("战斗结算", turn.input());
    }

    @Test
    void includesHealStatusAndJoinHighlightsInDetailedEventAndPersonalMemories() {
        EventStore eventStore = mock(EventStore.class);
        MemoryStore memoryStore = mock(MemoryStore.class);
        IdGen idGen = mock(IdGen.class);
        when(idGen.next("e")).thenReturn("e_combat02");
        when(idGen.next("m")).thenReturn("m_1", "m_2", "m_3");

        SaveState state = SaveState.builder().slot("slot1").day(3).hour(10).minute(0)
                .locationId("r_home").playerId("c_hero").data(new LinkedHashMap<>()).build();
        CombatState finalState = new CombatState("enc_2", 2, List.of("c_hero", "c_enemy", "c_ally"), 0,
                List.of(
                        new CombatantState("c_hero", "沈砚", "allies", 10, 10, List.of()),
                        new CombatantState("c_enemy", "敌人", "enemies", 0, 8, List.of("prone")),
                        new CombatantState("c_ally", "阿岚", "allies", 1, 10, List.of())),
                2, 3L, List.of(
                new CombatLogEntry(1, CombatLogKind.JOIN, "c_ally", "", 0, "side=allies",
                        new CombatVitals(10, 10), null),
                new CombatLogEntry(2, CombatLogKind.HEAL, "c_ally", "c_hero", 5, "",
                        new CombatVitals(1, 10), new CombatVitals(5, 10)),
                new CombatLogEntry(2, CombatLogKind.DAMAGE, "c_hero", "c_enemy", 4, "",
                        new CombatVitals(10, 10), new CombatVitals(8, 8)),
                new CombatLogEntry(2, CombatLogKind.STATUS_ADD, "c_hero", "c_enemy", 0, "prone",
                        new CombatVitals(10, 10), new CombatVitals(4, 8))));
        CombatOutcome outcome = new CombatOutcome("enc_2", "allies", List.of("allies"), List.of("enemies"),
                List.of("c_hero", "c_ally"), List.of("c_enemy"), 2, 2, 3L);

        Event event = new CombatOutcomeApplier(eventStore, memoryStore, idGen)
                .apply(state, outcome, finalState, 6);

        assertTrue(event.getSummary().contains("阿岚（当时 HP 10/10）加入战斗（allies 阵营）"), event.getSummary());
        assertTrue(event.getSummary().contains("阿岚（当时 HP 1/10）治疗 沈砚（当时 HP 5/10）5 点生命"), event.getSummary());
        assertTrue(event.getSummary().contains("沈砚（当时 HP 10/10）对 敌人（当时 HP 8/8）造成 4 点伤害"), event.getSummary());
        assertTrue(event.getSummary().contains("沈砚（当时 HP 10/10）对 敌人（当时 HP 4/8）施加状态 prone"), event.getSummary());

        ArgumentCaptor<Memory> captor = ArgumentCaptor.forClass(Memory.class);
        verify(memoryStore, times(3)).save(captor.capture());
        Memory hero = captor.getAllValues().get(0);
        assertTrue(hero.getNote().contains("阿岚（当时 HP 1/10）治疗 你（当时 HP 5/10）5 点生命"), hero.getNote());
        assertTrue(hero.getNote().contains("你（当时 HP 10/10）对 敌人（当时 HP 8/8）造成 4 点伤害"), hero.getNote());
        assertTrue(hero.getNote().contains("你（当时 HP 10/10）对 敌人（当时 HP 4/8）施加状态 prone"), hero.getNote());
        assertEquals(",c_enemy,c_ally,", hero.getSubjectIds());
        Memory ally = captor.getAllValues().get(2);
        assertTrue(ally.getNote().contains("你（当时 HP 10/10）加入战斗（allies 阵营）"), ally.getNote());
        assertTrue(ally.getNote().contains("你（当时 HP 1/10）治疗 沈砚（当时 HP 5/10）5 点生命"), ally.getNote());
        assertFalse(ally.getNote().contains("prone"), "未参与的状态日志不写进个人记忆");
    }
}
