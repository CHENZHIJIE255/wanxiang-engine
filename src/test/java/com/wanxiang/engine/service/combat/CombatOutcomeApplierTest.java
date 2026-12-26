package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.combat.CombatCheckOutcome;
import com.wanxiang.engine.domain.combat.CombatIntent;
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
import com.wanxiang.engine.service.character.CharacterViewBuilder;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.store.EventStore;
import com.wanxiang.engine.service.store.MemoryStore;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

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

        CharacterViewBuilder viewBuilder = mock(CharacterViewBuilder.class);
        when(viewBuilder.onSceneActorIds(state)).thenReturn(Set.of("c_hero", "c_witness"));
        Event event = new CombatOutcomeApplier(eventStore, memoryStore, idGen, viewBuilder)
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
        verify(eventStore, times(3)).saveEventActor(actorCaptor.capture());
        assertEquals(List.of("c_hero", "c_enemy", "c_witness"),
                actorCaptor.getAllValues().stream().map(EventActor::getActorId).toList());
        assertTrue(actorCaptor.getAllValues().stream().allMatch(a -> "e_combat01".equals(a.getEventId())));
        assertEquals("WITNESS", actorCaptor.getAllValues().get(2).getRole().name(),
                "在场未参战者只记录事件目击；不生成战斗记忆");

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
                new CombatLogEntry(2, CombatLogKind.ACTION, "c_hero", "c_enemy", 0, "basic_attack",
                        new CombatVitals(10, 10), null,
                        new CombatIntent("basic_attack", "基础攻击", List.of("c_enemy"), "打倒敌人"), null),
                new CombatLogEntry(2, CombatLogKind.CHECK, "c_hero", "c_enemy", 2,
                        "formula=1d20 rolls=[14] total=14 dc=12 success=true margin=2",
                        new CombatVitals(10, 10), null,
                        new CombatIntent("basic_attack", "基础攻击", List.of("c_enemy"), "打倒敌人"),
                        new CombatCheckOutcome("attack", true, 14, 12, 2)),
                new CombatLogEntry(2, CombatLogKind.ACTION, "c_enemy", "c_hero", 0, "basic_attack",
                        new CombatVitals(4, 8), null,
                        new CombatIntent("basic_attack", "基础攻击", List.of("c_hero"), "反击"), null),
                new CombatLogEntry(2, CombatLogKind.CHECK, "c_enemy", "c_hero", -4,
                        "formula=1d20 rolls=[2] total=8 dc=12 success=false margin=-4",
                        new CombatVitals(4, 8), null,
                        new CombatIntent("basic_attack", "基础攻击", List.of("c_hero"), "反击"),
                        new CombatCheckOutcome("attack", false, 8, 12, -4)),
                new CombatLogEntry(2, CombatLogKind.HEAL, "c_ally", "c_hero", 5, "",
                        new CombatVitals(1, 10), new CombatVitals(5, 10)),
                new CombatLogEntry(2, CombatLogKind.DAMAGE, "c_hero", "c_enemy", 4, "",
                        new CombatVitals(10, 10), new CombatVitals(8, 8)),
                new CombatLogEntry(2, CombatLogKind.STATUS_ADD, "c_hero", "c_enemy", 0, "prone",
                        new CombatVitals(10, 10), new CombatVitals(4, 8))));
        CombatOutcome outcome = new CombatOutcome("enc_2", "allies", List.of("allies"), List.of("enemies"),
                List.of("c_hero", "c_ally"), List.of("c_enemy"), 2, 2, 3L);

        CharacterViewBuilder viewBuilder = mock(CharacterViewBuilder.class);
        when(viewBuilder.onSceneActorIds(state)).thenReturn(Set.of());
        Event event = new CombatOutcomeApplier(eventStore, memoryStore, idGen, viewBuilder)
                .apply(state, outcome, finalState, 6);

        assertTrue(event.getSummary().contains("阿岚（当时 HP 10/10）加入战斗（allies 阵营）"), event.getSummary());
        assertTrue(event.getSummary().contains("沈砚 意图使用 基础攻击 对 敌人（打倒敌人）"), event.getSummary());
        assertTrue(event.getSummary().contains("沈砚 的 基础攻击 检定成功（14/12）"), event.getSummary());
        assertTrue(event.getSummary().contains("阿岚（当时 HP 1/10）治疗 沈砚（当时 HP 5/10）5 点生命"), event.getSummary());
        assertTrue(event.getSummary().contains("沈砚（当时 HP 10/10）对 敌人（当时 HP 8/8）造成 4 点伤害"), event.getSummary());
        assertTrue(event.getSummary().contains("沈砚（当时 HP 10/10）对 敌人（当时 HP 4/8）施加状态 prone"), event.getSummary());

        ArgumentCaptor<Memory> captor = ArgumentCaptor.forClass(Memory.class);
        verify(memoryStore, times(3)).save(captor.capture());
        Memory hero = captor.getAllValues().get(0);
        assertTrue(hero.getNote().contains("敌人 曾以你为目标 1 次（命中 0 次，造成 0 点伤害）"), hero.getNote());
        assertTrue(hero.getNote().contains("阿岚 曾治疗你 5 点生命"), hero.getNote());
        assertTrue(hero.getNote().contains("你 意图使用 基础攻击 对 敌人（打倒敌人）"), hero.getNote());
        assertTrue(hero.getNote().contains("你 的 基础攻击 检定成功（14/12）"), hero.getNote());
        assertTrue(hero.getNote().contains("敌人 意图使用 基础攻击 对 你（反击）"), hero.getNote());
        assertTrue(hero.getNote().contains("敌人 的 基础攻击 检定失败（8/12）"), hero.getNote());
        assertTrue(hero.getNote().contains("阿岚（当时 HP 1/10）治疗 你（当时 HP 5/10）5 点生命"), hero.getNote());
        assertTrue(hero.getNote().contains("你（当时 HP 10/10）对 敌人（当时 HP 8/8）造成 4 点伤害"), hero.getNote());
        assertTrue(hero.getNote().contains("你（当时 HP 10/10）对 敌人（当时 HP 4/8）施加状态 prone"), hero.getNote());
        assertEquals(",c_enemy,c_ally,", hero.getSubjectIds());
        assertTrue(hero.getKeywords().contains("attacked_me"));
        assertTrue(hero.getKeywords().contains("healed_me"));
        Memory ally = captor.getAllValues().get(2);
        assertTrue(ally.getNote().contains("你（当时 HP 10/10）加入战斗（allies 阵营）"), ally.getNote());
        assertTrue(ally.getNote().contains("你（当时 HP 1/10）治疗 沈砚（当时 HP 5/10）5 点生命"), ally.getNote());
        assertFalse(ally.getNote().contains("prone"), "未参与的状态日志不写进个人记忆");
    }

    @Test
    void usesGatedAiMemoryDraftForMatchingActorAndKeepsEngineMetadata() {
        EventStore eventStore = mock(EventStore.class);
        MemoryStore memoryStore = mock(MemoryStore.class);
        IdGen idGen = mock(IdGen.class);
        when(idGen.next("e")).thenReturn("e_combat03");
        when(idGen.next("m")).thenReturn("m_hero", "m_enemy");
        SaveState state = SaveState.builder().slot("slot1").day(1).hour(8).minute(0)
                .locationId("r_home").playerId("c_hero").data(new LinkedHashMap<>()).build();
        CombatState finalState = new CombatState("enc_3", 1, List.of("c_hero", "c_enemy"), 0,
                List.of(
                        new CombatantState("c_hero", "沈砚", "allies", 8, 10, List.of()),
                        new CombatantState("c_enemy", "敌人", "enemies", 0, 8, List.of())),
                0, 2L, List.of(
                new CombatLogEntry(1, CombatLogKind.DAMAGE, "c_hero", "c_enemy", 8, "",
                        new CombatVitals(8, 10), new CombatVitals(8, 8))));
        CombatOutcome outcome = new CombatOutcome("enc_3", "allies", List.of("allies"), List.of("enemies"),
                List.of("c_hero"), List.of("c_enemy"), 1, 0, 2L);
        CharacterViewBuilder viewBuilder = mock(CharacterViewBuilder.class);
        when(viewBuilder.onSceneActorIds(state)).thenReturn(Set.of());
        com.wanxiang.engine.domain.combat.CombatMemoryDraft draft =
                new com.wanxiang.engine.domain.combat.CombatMemoryDraft(
                        "c_enemy", "沈砚抢先开枪，我记住他。", "愤怒", 0.88, true);

        new CombatOutcomeApplier(eventStore, memoryStore, idGen, viewBuilder)
                .apply(state, outcome, finalState, 4, List.of(draft));

        ArgumentCaptor<Memory> captor = ArgumentCaptor.forClass(Memory.class);
        verify(memoryStore, times(2)).save(captor.capture());
        Memory hero = captor.getAllValues().get(0);
        Memory enemy = captor.getAllValues().get(1);
        assertTrue(hero.getNote().contains("战斗胜利"), hero.getNote());
        assertEquals(0.75, hero.getSalience());
        assertEquals("沈砚抢先开枪，我记住他。", enemy.getNote());
        assertEquals("愤怒", enemy.getEmotion());
        assertEquals(0.88, enemy.getSalience());
        assertEquals(",c_hero,", enemy.getSubjectIds(), "subjectIds 仍由引擎生成");
        assertTrue(enemy.getKeywords().contains("attacked_me"));
        assertEquals("combat", enemy.getKind());
        assertEquals("e_combat03", enemy.getEventId());
        assertEquals(Integer.valueOf(4), enemy.getTurnNo());
    }
}
