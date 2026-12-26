package com.wanxiang.engine.domain.combat;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CombatStateTest {

    private CombatState state() {
        return new CombatState("enc_1", 1, List.of("c_hero", "c_enemy"), 0,
                List.of(
                        new CombatantState("c_hero", "沈砚", "ally", 10, 10, List.of()),
                        new CombatantState("c_enemy", "敌人", "enemy", 8, 8, List.of())),
                0, 0L, List.of());
    }

    @Test
    void damageAndHealClampAndDoNotAutoApplyDeath() {
        CombatState afterDamage = state().damage("c_enemy", 20);
        assertEquals(0, afterDamage.combatant("c_enemy").orElseThrow().currentHp());
        assertTrue(afterDamage.combatant("c_enemy").orElseThrow().statusIds().isEmpty(),
                "HP 归零不自动等于死亡/添加状态");

        CombatState healed = afterDamage.heal("c_enemy", 5).heal("c_enemy", 99);
        assertEquals(8, healed.combatant("c_enemy").orElseThrow().currentHp());
        assertThrows(IllegalArgumentException.class, () -> state().damage("missing", 1));
        assertThrows(IllegalArgumentException.class, () -> state().damage("c_hero", -1));
    }

    @Test
    void statusesAreUniqueAndRemovable() {
        CombatState withStatus = state().addStatus("c_hero", "prone").addStatus("c_hero", "prone");
        assertEquals(List.of("prone"), withStatus.combatant("c_hero").orElseThrow().statusIds());
        assertTrue(withStatus.removeStatus("c_hero", "prone").combatant("c_hero").orElseThrow().statusIds().isEmpty());
    }

    @Test
    void advanceTurnWrapsAndIncrementsRound() {
        CombatState first = state().advanceTurn();
        assertEquals(1, first.activeTurnIndex());
        assertEquals(1, first.roundNo());
        CombatState wrapped = first.advanceTurn();
        assertEquals(0, wrapped.activeTurnIndex());
        assertEquals(2, wrapped.roundNo());
        assertEquals(1, wrapped.elapsedMinutes());
        assertEquals(1, new CombatState("enc_2", 1, List.of(), 0, List.of(), 0, 0L, List.of()).advanceTurn().roundNo());
    }

    @Test
    void requiresNonBlankSideAndCapsLogAtLatestEntries() {
        assertThrows(IllegalArgumentException.class,
                () -> new CombatantState("c_1", "甲", " ", 10, 10, List.of()));
        CombatState current = state();
        for (int i = 0; i < CombatState.MAX_LOG_ENTRIES + 5; i++) {
            current = current.appendLog(new CombatLogEntry(1, CombatLogKind.ACTION, "c_hero", "c_enemy", i, "e" + i));
        }
        assertEquals(CombatState.MAX_LOG_ENTRIES, current.log().size());
        assertEquals("e5", current.log().get(0).detail(), "超出上限时裁剪最旧日志");
        assertEquals("e204", current.log().get(current.log().size() - 1).detail());
        CombatState oversized = new CombatState("enc_cap", 1, List.of(), 0, List.of(), 0, 0L, current.log());
        assertEquals(CombatState.MAX_LOG_ENTRIES, oversized.log().size());
    }

    @Test
    void logVitalsRoundTripThroughStateCodec() {
        CombatState state = state().appendLog(new CombatLogEntry(1, CombatLogKind.HEAL, "c_hero", "c_enemy", 3, "",
                new CombatVitals(2, 10, List.of("focused")), new CombatVitals(2, 8)));
        state = state.appendLog(new CombatLogEntry(1, CombatLogKind.CHECK, "c_hero", "c_enemy", 2, "detail",
                new CombatVitals(2, 10), null,
                new CombatIntent("basic_attack", "基础攻击", List.of("c_enemy"), "压制"),
                new CombatCheckOutcome("attack", true, 14, 12, 2)));
        CombatState restored = CombatState.fromMap(state.toMap());
        assertNotNull(restored);
        CombatLogEntry log = restored.log().get(0);
        assertEquals(2, log.actorVitals().currentHp());
        assertEquals(10, log.actorVitals().maxHp());
        assertEquals(List.of("focused"), log.actorVitals().statusIds());
        assertEquals(2, log.targetVitals().currentHp());
        assertEquals(8, log.targetVitals().maxHp());
        CombatLogEntry check = restored.log().get(1);
        assertEquals("基础攻击", check.intent().actionName());
        assertEquals(List.of("c_enemy"), check.intent().targetIds());
        assertEquals("压制", check.intent().reason());
        assertTrue(check.check().success());
        assertEquals(14, check.check().total());
        assertEquals(12, check.check().dc());
    }

    @Test
    void transitionsPreserveRevisionUntilExplicitCommitRevision() {
        CombatState base = state().withRevision(4);
        assertEquals(4, base.damage("c_enemy", 1).revision());
        assertEquals(4, base.advanceTurn().revision());
        assertEquals(5, base.withRevision(5).revision());
        assertThrows(IllegalArgumentException.class, () -> base.withRevision(-1));
    }
}
