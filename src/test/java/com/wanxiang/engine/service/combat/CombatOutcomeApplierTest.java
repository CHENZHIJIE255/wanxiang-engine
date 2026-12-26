package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.combat.CombatOutcome;
import com.wanxiang.engine.domain.combat.CombatState;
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
                15, 4L, List.of());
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
                && "combat".equals(m.getKind()) && Integer.valueOf(5).equals(m.getTurnNo())));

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
}
