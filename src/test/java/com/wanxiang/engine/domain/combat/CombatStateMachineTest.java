package com.wanxiang.engine.domain.combat;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CombatStateMachineTest {

    private CombatState state() {
        return new CombatState("enc_1", 1, List.of("c_hero", "c_enemy"), 0,
                List.of(
                        new CombatantState("c_hero", "沈砚", "ally", 10, 10, List.of()),
                        new CombatantState("c_enemy", "敌人", "enemy", 8, 8, List.of())),
                0, 2L, List.of());
    }

    @Test
    void damageAndHealAreTransitionsWithLogs() {
        CombatState damaged = CombatStateMachine.apply(state(), new DamageCommand("c_hero", "c_enemy", 3));
        assertEquals(5, damaged.combatant("c_enemy").orElseThrow().currentHp());
        assertEquals(2L, damaged.revision(), "纯转换不改 revision");
        assertEquals(1, damaged.log().size());
        assertEquals(CombatLogKind.DAMAGE, damaged.log().get(0).kind());
        assertEquals(3, damaged.log().get(0).amount());
        assertEquals("c_hero", damaged.log().get(0).actorId());
        assertEquals("c_enemy", damaged.log().get(0).targetId());

        CombatState healed = CombatStateMachine.apply(damaged, new HealCommand("c_hero", "c_enemy", 99));
        assertEquals(8, healed.combatant("c_enemy").orElseThrow().currentHp());
        assertEquals(CombatLogKind.HEAL, healed.log().get(1).kind());
        assertEquals(3, healed.log().get(1).amount());
    }

    @Test
    void statusTransitionsAreIdempotentAndLoggedOnlyOnChange() {
        CombatState added = CombatStateMachine.apply(state(), new AddStatusCommand("c_hero", "c_enemy", "prone"));
        assertEquals(List.of("prone"), added.combatant("c_enemy").orElseThrow().statusIds());
        assertEquals(1, added.log().size());
        CombatState same = CombatStateMachine.apply(added, new AddStatusCommand("c_hero", "c_enemy", "prone"));
        assertEquals(1, same.log().size());
        CombatState removed = CombatStateMachine.apply(same, new RemoveStatusCommand("c_hero", "c_enemy", "prone"));
        assertTrue(removed.combatant("c_enemy").orElseThrow().statusIds().isEmpty());
        assertEquals(2, removed.log().size());
    }

    @Test
    void joinAppendsTurnOrderWithoutMovingActiveIndex() {
        CombatState initial = state().advanceTurn();
        assertEquals(1, initial.activeTurnIndex());
        CombatState joined = CombatStateMachine.apply(initial,
                new JoinCombatCommand(new CombatantState("c_ally", "阿岚", "ally", 6, 6, List.of())));
        assertEquals(List.of("c_hero", "c_enemy", "c_ally"), joined.turnOrder());
        assertEquals(1, joined.activeTurnIndex());
        assertEquals(1, joined.roundNo());
        assertEquals(CombatLogKind.JOIN, joined.log().get(joined.log().size() - 1).kind());
        assertThrows(IllegalArgumentException.class, () -> CombatStateMachine.apply(joined,
                new JoinCombatCommand(new CombatantState("c_ally", "阿岚", "ally", 6, 6, List.of()))));
        assertThrows(IllegalArgumentException.class, () -> new CombatantState("c_bad", "无阵营", "", 6, 6, List.of()));
    }

    @Test
    void advanceTurnLogsAndRoundWraps() {
        CombatState next = CombatStateMachine.apply(state(), new AdvanceTurnCommand());
        assertEquals(1, next.activeTurnIndex());
        assertEquals(1, next.roundNo());
        assertEquals(CombatLogKind.TURN_ADVANCE, next.log().get(0).kind());
        CombatState wrapped = CombatStateMachine.apply(next, new AdvanceTurnCommand());
        assertEquals(0, wrapped.activeTurnIndex());
        assertEquals(2, wrapped.roundNo());
        assertEquals(1, wrapped.elapsedMinutes(), "每完成一圈抽象回合消耗 1 分钟");
        assertEquals(2, wrapped.log().get(1).roundNo());
    }

    @Test
    void advanceTurnSkipsInactiveCombatants() {
        CombatState state = new CombatState("enc_1", 1, List.of("c_hero", "c_down", "c_enemy"), 0,
                List.of(
                        new CombatantState("c_hero", "沈砚", "ally", 10, 10, List.of()),
                        new CombatantState("c_down", "倒地者", "ally", 0, 10, List.of()),
                        new CombatantState("c_enemy", "敌人", "enemy", 8, 8, List.of())),
                0, 0L, List.of());
        CombatState next = CombatStateMachine.apply(state, new AdvanceTurnCommand());
        assertEquals(2, next.activeTurnIndex(), "应跳过 HP 0 的队友");
        assertEquals(1, next.roundNo());
        assertEquals("c_enemy", next.turnOrder().get(next.activeTurnIndex()));
    }

    @Test
    void effectLogsCaptureActorAndTargetVitalsAtActionTime() {
        CombatState state = new CombatState("enc_1", 1, List.of("c_ally", "c_hero", "c_enemy"), 0,
                List.of(
                        new CombatantState("c_ally", "阿岚", "ally", 1, 10, List.of("poisoned")),
                        new CombatantState("c_hero", "沈砚", "ally", 5, 10, List.of()),
                        new CombatantState("c_enemy", "敌人", "enemy", 8, 8, List.of())),
                0, 0L, List.of());
        CombatState healed = CombatStateMachine.apply(state, new HealCommand("c_ally", "c_hero", 5));
        CombatLogEntry healLog = healed.log().get(0);
        assertEquals(CombatLogKind.HEAL, healLog.kind());
        assertEquals(1, healLog.actorVitals().currentHp());
        assertEquals(10, healLog.actorVitals().maxHp());
        assertEquals(List.of("poisoned"), healLog.actorVitals().statusIds());
        assertEquals(5, healLog.targetVitals().currentHp());
        assertEquals(10, healLog.targetVitals().maxHp());
        assertEquals(5, healLog.amount());
        assertEquals(10, healed.combatant("c_hero").orElseThrow().currentHp());

        CombatState damaged = CombatStateMachine.apply(healed, new DamageCommand("c_hero", "c_enemy", 4));
        CombatLogEntry damageLog = damaged.log().get(1);
        assertEquals(10, damageLog.actorVitals().currentHp(), "记录动作发生时的行动者 HP");
        assertEquals(8, damageLog.targetVitals().currentHp(), "记录动作发生前的目标 HP");
        assertEquals(4, damageLog.amount());
        assertEquals(4, damaged.combatant("c_enemy").orElseThrow().currentHp());

        CombatState status = CombatStateMachine.apply(damaged, new AddStatusCommand("c_hero", "c_enemy", "prone"));
        CombatLogEntry statusLog = status.log().get(2);
        assertEquals(4, statusLog.targetVitals().currentHp());
        assertEquals("prone", statusLog.detail());
    }

    @Test
    void invalidCommandsDoNotChangeState() {
        CombatState base = state();
        assertThrows(IllegalArgumentException.class,
                () -> CombatStateMachine.apply(base, new DamageCommand("c_hero", "missing", 1)));
        assertThrows(IllegalArgumentException.class,
                () -> CombatStateMachine.apply(base, new DamageCommand("missing", "c_enemy", 1)));
        assertThrows(IllegalArgumentException.class,
                () -> CombatStateMachine.apply(base, new DamageCommand("c_hero", "c_enemy", 0)));
        assertThrows(IllegalArgumentException.class,
                () -> CombatStateMachine.apply(base, new AddStatusCommand("c_hero", "c_enemy", " ")));
        assertEquals(base, base, "失败的转换不应修改原状态");
        assertTrue(base.log().isEmpty());
    }
}
