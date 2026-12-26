package com.wanxiang.engine.domain.combat;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CombatEndEvaluatorTest {

    private CombatantState combatant(String id, String side, int hp, String... statuses) {
        return new CombatantState(id, id, side, hp, 10, List.of(statuses));
    }

    @Test
    void endsOnlyWhenAtMostOneActiveSideRemains() {
        CombatState twoSides = new CombatState("enc_1", 1, List.of("a", "b"), 0,
                List.of(combatant("a", "ally", 5), combatant("b", "enemy", 5)), 0, 0L, List.of());
        assertFalse(CombatEndEvaluator.isEnded(twoSides));
        assertTrue(CombatEndEvaluator.outcomeIfEnded(twoSides).isEmpty());

        CombatState enemyDown = new CombatState("enc_1", 1, List.of("a", "b"), 0,
                List.of(combatant("a", "ally", 5), combatant("b", "enemy", 0)), 0, 0L, List.of());
        assertTrue(CombatEndEvaluator.isEnded(enemyDown));
        CombatOutcome outcome = CombatEndEvaluator.outcomeIfEnded(enemyDown).orElseThrow();
        assertEquals("ally", outcome.winningSideId());
        assertEquals(List.of("ally"), outcome.survivingSideIds());
        assertEquals(List.of("enemy"), outcome.eliminatedSideIds());
        assertEquals(List.of("a"), outcome.activeActorIds());
        assertEquals(List.of("b"), outcome.defeatedActorIds());
    }

    @Test
    void terminalStatusesIncapacitateWithoutRequiringZeroHp() {
        CombatState state = new CombatState("enc_1", 1, List.of("a", "b"), 0,
                List.of(combatant("a", "ally", 5), combatant("b", "enemy", 8, "unconscious")), 0, 0L, List.of());
        assertTrue(CombatEndEvaluator.isEnded(state));
        assertEquals("ally", CombatEndEvaluator.outcomeIfEnded(state).orElseThrow().winningSideId());
    }

    @Test
    void threeWayCombatContinuesUntilTwoSidesEliminatedAndSupportsDraw() {
        CombatState threeWay = new CombatState("enc_1", 1, List.of("a", "b", "c"), 0,
                List.of(combatant("a", "red", 5), combatant("b", "blue", 5), combatant("c", "green", 5)),
                0, 0L, List.of());
        assertFalse(CombatEndEvaluator.isEnded(threeWay));

        CombatState twoLeft = new CombatState("enc_1", 2, List.of("a", "b", "c"), 0,
                List.of(combatant("a", "red", 5), combatant("b", "blue", 5), combatant("c", "green", 0)),
                0, 0L, List.of());
        assertFalse(CombatEndEvaluator.isEnded(twoLeft));

        CombatState oneLeft = new CombatState("enc_1", 3, List.of("a", "b", "c"), 0,
                List.of(combatant("a", "red", 5), combatant("b", "blue", 0), combatant("c", "green", 0, "fled")),
                0, 0L, List.of());
        CombatOutcome outcome = CombatEndEvaluator.outcomeIfEnded(oneLeft).orElseThrow();
        assertEquals("red", outcome.winningSideId());
        assertEquals(List.of("blue", "green"), outcome.eliminatedSideIds());

        CombatState draw = new CombatState("enc_2", 1, List.of("a", "b"), 0,
                List.of(combatant("a", "red", 0), combatant("b", "blue", 0)), 0, 0L, List.of());
        CombatOutcome drawOutcome = CombatEndEvaluator.outcomeIfEnded(draw).orElseThrow();
        assertNull(drawOutcome.winningSideId());
        assertTrue(drawOutcome.survivingSideIds().isEmpty());
    }
}
