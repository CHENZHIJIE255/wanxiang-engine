package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.combat.ActionDef;
import com.wanxiang.engine.domain.combat.ActionTargetMode;
import com.wanxiang.engine.domain.combat.CombatActionRequest;
import com.wanxiang.engine.domain.combat.CombatLogKind;
import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.domain.combat.CombatantState;
import com.wanxiang.engine.domain.combat.Effect;
import com.wanxiang.engine.domain.combat.EffectTarget;
import com.wanxiang.engine.domain.combat.Requirement;
import com.wanxiang.engine.domain.combat.StatBlock;
import com.wanxiang.engine.domain.rules.FormulaAst;
import com.wanxiang.engine.domain.rules.ValueType;
import com.wanxiang.engine.service.rules.CheckService;
import com.wanxiang.engine.service.rules.DiceRoller;
import com.wanxiang.engine.service.rules.FormulaEvaluator;
import com.wanxiang.engine.service.rules.FunctionRegistry;
import com.wanxiang.engine.service.rules.RuleFormulaCompiler;
import com.wanxiang.engine.service.rules.RuleFormulaTypeChecker;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CombatActionResolverTest {

    private RandomGenerator random;
    private FunctionRegistry registry;
    private RuleFormulaCompiler compiler;
    private CombatActionCatalog catalog;
    private CombatActionResolver resolver;

    @BeforeEach
    void setUp() {
        random = mock(RandomGenerator.class);
        DiceRoller roller = new DiceRoller(random);
        registry = new FunctionRegistry();
        compiler = new RuleFormulaCompiler();
        catalog = new CombatActionCatalog();
        resolver = new CombatActionResolver(catalog, new CheckService(roller),
                new FormulaEvaluator(registry, roller), new CombatFormulaContextFactory(), compiler);
    }

    private CombatState state() {
        return new CombatState("enc_1", 1, List.of("c_hero", "c_enemy"), 0,
                List.of(
                        new CombatantState("c_hero", "沈砚", "ally", 10, 10, List.of()),
                        new CombatantState("c_enemy", "敌人", "enemy", 8, 8, List.of())),
                0, 0L, List.of());
    }

    @Test
    void basicAttackSuccessAppliesDamageAndAdvancesTurn() {
        when(random.nextInt(20)).thenReturn(12);
        when(random.nextInt(6)).thenReturn(3);
        CombatResolution resolution = resolver.resolve(state(),
                new CombatActionRequest("c_hero", CombatActionCatalog.BASIC_ATTACK, List.of("c_enemy"), "压制敌人"));

        CombatState next = resolution.state();
        assertEquals(4, next.combatant("c_enemy").orElseThrow().currentHp());
        assertEquals(1, next.activeTurnIndex());
        assertEquals(1, resolution.checks().size());
        assertTrue(resolution.checks().get(0).success());
        assertEquals(13, resolution.checks().get(0).total());
        com.wanxiang.engine.domain.combat.CombatLogEntry actionLog = next.log().stream()
                .filter(e -> e.kind() == CombatLogKind.ACTION).findFirst().orElseThrow();
        assertEquals("basic_attack", actionLog.intent().actionId());
        assertEquals("基础攻击", actionLog.intent().actionName());
        assertEquals(List.of("c_enemy"), actionLog.intent().targetIds());
        assertEquals("压制敌人", actionLog.intent().reason());
        com.wanxiang.engine.domain.combat.CombatLogEntry checkLog = next.log().stream()
                .filter(e -> e.kind() == CombatLogKind.CHECK).findFirst().orElseThrow();
        assertTrue(checkLog.check().success());
        assertEquals(13, checkLog.check().total());
        assertEquals(12, checkLog.check().dc());
        assertEquals(List.of("c_enemy"), checkLog.intent().targetIds());
        assertTrue(next.log().stream().anyMatch(e -> e.kind() == CombatLogKind.DAMAGE && e.amount() == 4));
        assertTrue(next.log().stream().anyMatch(e -> e.kind() == CombatLogKind.TURN_ADVANCE));
    }

    @Test
    void failedCheckSkipsEffectsButConsumesTurn() {
        when(random.nextInt(20)).thenReturn(5);
        CombatResolution resolution = resolver.resolve(state(),
                new CombatActionRequest("c_hero", CombatActionCatalog.BASIC_ATTACK, List.of("c_enemy")));

        CombatState next = resolution.state();
        assertEquals(8, next.combatant("c_enemy").orElseThrow().currentHp());
        assertEquals(1, next.activeTurnIndex());
        assertFalse(resolution.checks().get(0).success());
        assertTrue(next.log().stream().noneMatch(e -> e.kind() == CombatLogKind.DAMAGE));
        assertTrue(next.log().stream().anyMatch(e -> e.kind() == CombatLogKind.CHECK));
    }

    @Test
    void selfActionAddsStatusWithoutCheck() {
        CombatResolution resolution = resolver.resolve(state(),
                new CombatActionRequest("c_hero", CombatActionCatalog.DEFEND, List.of()));
        CombatState next = resolution.state();
        assertTrue(next.combatant("c_hero").orElseThrow().statusIds().contains("defending"));
        assertEquals(1, next.activeTurnIndex());
        assertTrue(resolution.checks().isEmpty());
        assertTrue(next.log().stream().anyMatch(e -> e.kind() == CombatLogKind.STATUS_ADD));
    }

    @Test
    void rejectsInactiveActorInvalidTargetsAndUnmetRequirements() {
        assertThrows(IllegalStateException.class, () -> resolver.resolve(state(),
                new CombatActionRequest("c_enemy", CombatActionCatalog.BASIC_ATTACK, List.of("c_hero"))));
        assertThrows(IllegalArgumentException.class, () -> resolver.resolve(state(),
                new CombatActionRequest("c_hero", CombatActionCatalog.BASIC_ATTACK, List.of("c_hero"))));
        assertThrows(IllegalArgumentException.class, () -> resolver.resolve(state(),
                new CombatActionRequest("c_hero", CombatActionCatalog.BASIC_ATTACK, List.of("missing"))));
        assertThrows(IllegalArgumentException.class, () -> resolver.resolve(state(),
                new CombatActionRequest("c_hero", "unknown_action", List.of("c_enemy"))));
        assertThrows(IllegalArgumentException.class, () -> resolver.resolve(state(),
                new CombatActionRequest("c_hero", CombatActionCatalog.DEFEND, List.of("c_enemy"))));

        catalog.register(new ActionDef("power_strike", "重击", ActionTargetMode.SINGLE_OPPONENT,
                List.of(new Requirement.HasStatus("focused"), new Requirement.Not(new Requirement.HpAtMost(10))),
                null, List.of(new Effect.Damage(EffectTarget.TARGET, "1d6"))));
        assertThrows(IllegalStateException.class, () -> resolver.resolve(state(),
                new CombatActionRequest("c_hero", "power_strike", List.of("c_enemy"))));
    }

    @Test
    void enumeratesOnlyLegalActionsAndTargetsForActiveCombatant() {
        CombatState state = new CombatState("enc_1", 1, List.of("c_hero", "c_enemy", "c_enemy2", "c_dead"), 0,
                List.of(
                        new CombatantState("c_hero", "沈砚", "ally", 10, 10, List.of()),
                        new CombatantState("c_enemy", "敌人甲", "enemy", 8, 8, List.of()),
                        new CombatantState("c_enemy2", "敌人乙", "enemy", 3, 8, List.of()),
                        new CombatantState("c_dead", "倒地敌人", "enemy", 0, 8, List.of())),
                0, 0L, List.of());

        List<com.wanxiang.engine.domain.combat.CombatLegalAction> base = resolver.legalActions(state);
        assertEquals(List.of(CombatActionCatalog.BASIC_ATTACK, CombatActionCatalog.DEFEND),
                base.stream().map(com.wanxiang.engine.domain.combat.CombatLegalAction::actionId).toList());
        assertEquals(List.of("c_enemy", "c_enemy2"), base.get(0).legalTargetIds(),
                "倒地目标不可选，只枚举活跃敌对目标");
        assertTrue(base.get(1).legalTargetIds().isEmpty(), "SELF 行动不需要目标");

        FormulaAst condition = compiler.parse("target.hp < 5");
        RuleFormulaTypeChecker.check(condition, Map.of("target.hp", ValueType.INT), registry);
        catalog.register(new ActionDef("finish_blow", "收割", ActionTargetMode.SINGLE_OPPONENT,
                List.of(), null, List.of(new Effect.Damage(EffectTarget.TARGET, "1d4")), condition));
        List<com.wanxiang.engine.domain.combat.CombatLegalAction> conditional = resolver.legalActions(state);
        com.wanxiang.engine.domain.combat.CombatLegalAction finish = conditional.stream()
                .filter(a -> "finish_blow".equals(a.actionId())).findFirst().orElseThrow();
        assertEquals(List.of("c_enemy2"), finish.legalTargetIds(), "条件公式按候选目标过滤");

        assertTrue(resolver.legalActions(new CombatState("enc_1", 1, List.of("c_hero", "c_enemy2"), 0,
                List.of(
                        new CombatantState("c_hero", "沈砚", "ally", 10, 10, List.of()),
                        new CombatantState("c_enemy2", "敌人乙", "enemy", 3, 8, List.of("dead"))),
                0, 0L, List.of())).isEmpty(), "战斗已结束或行动者不可行动时无合法动作");
    }

    @Test
    void swordQiUsesCombatSnapshotConditionAndFormulaDamage() {
        FormulaAst condition = compiler.parse(
                "all(hp > 50, hasStatus(\"focused\"), magical > 5, target.hp < 20)");
        RuleFormulaTypeChecker.check(condition, Map.of(
                "hp", ValueType.INT, "magical", ValueType.INT, "target.hp", ValueType.INT), registry);
        catalog.register(new ActionDef("sword_qi", "剑气", ActionTargetMode.SINGLE_OPPONENT,
                List.of(), null,
                List.of(new Effect.Damage(EffectTarget.TARGET, "(1d6 + magical) * 2")),
                condition));

        CombatState state = new CombatState("enc_1", 1, List.of("c_hero", "c_enemy"), 0,
                List.of(
                        new CombatantState("c_hero", "沈砚", "ally", 60, 100, List.of("focused"),
                                new StatBlock(Map.of("magical", 6))),
                        new CombatantState("c_enemy", "敌人", "enemy", 15, 20, List.of())),
                0, 0L, List.of());
        when(random.nextInt(6)).thenReturn(3);
        CombatResolution resolution = resolver.resolve(state,
                new CombatActionRequest("c_hero", "sword_qi", List.of("c_enemy")));
        assertEquals(0, resolution.state().combatant("c_enemy").orElseThrow().currentHp());
        assertTrue(resolution.state().log().stream()
                .anyMatch(e -> e.kind() == CombatLogKind.DAMAGE && e.amount() == 15));
        assertEquals(0, resolution.state().activeTurnIndex(), "应跳过倒地的敌人回到唯一活跃者");
        assertEquals(2, resolution.state().roundNo());

        CombatState lowHp = new CombatState("enc_1", 1, List.of("c_hero", "c_enemy"), 0,
                List.of(
                        new CombatantState("c_hero", "沈砚", "ally", 40, 100, List.of("focused"),
                                new StatBlock(Map.of("magical", 6))),
                        new CombatantState("c_enemy", "敌人", "enemy", 15, 20, List.of())),
                0, 0L, List.of());
        assertThrows(IllegalStateException.class, () -> resolver.resolve(lowHp,
                new CombatActionRequest("c_hero", "sword_qi", List.of("c_enemy"))));
    }
}
