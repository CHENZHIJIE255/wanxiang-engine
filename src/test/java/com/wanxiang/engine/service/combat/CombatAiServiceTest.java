package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.combat.ActionDef;
import com.wanxiang.engine.domain.combat.ActionTargetMode;
import com.wanxiang.engine.domain.combat.CombatActionRequest;
import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.domain.combat.CombatantState;
import com.wanxiang.engine.domain.combat.Effect;
import com.wanxiang.engine.domain.combat.EffectTarget;
import com.wanxiang.engine.service.rules.CheckService;
import com.wanxiang.engine.service.rules.DiceRoller;
import com.wanxiang.engine.service.rules.FormulaEvaluator;
import com.wanxiang.engine.service.rules.FunctionRegistry;
import com.wanxiang.engine.service.rules.RuleFormulaCompiler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.random.RandomGenerator;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class CombatAiServiceTest {

    private CombatActionCatalog catalog;
    private CombatActionResolver resolver;
    private CombatAiService service;

    @BeforeEach
    void setUp() {
        catalog = new CombatActionCatalog();
        DiceRoller roller = new DiceRoller(mock(RandomGenerator.class));
        resolver = new CombatActionResolver(catalog, new CheckService(roller),
                new FormulaEvaluator(new FunctionRegistry(), roller), new CombatFormulaContextFactory(),
                new RuleFormulaCompiler());
        service = new CombatAiService(catalog, resolver);
    }

    @Test
    void choosesLegalDamagingActionAndWoundedTargetDeterministically() {
        CombatState state = new CombatState("enc_1", 1,
                List.of("c_hero", "c_enemy_full", "c_enemy_low", "c_dead"), 0,
                List.of(
                        new CombatantState("c_hero", "沈砚", "allies", 10, 10, List.of()),
                        new CombatantState("c_enemy_full", "满血敌人", "enemies", 8, 8, List.of()),
                        new CombatantState("c_enemy_low", "残血敌人", "enemies", 2, 8, List.of()),
                        new CombatantState("c_dead", "倒地敌人", "enemies", 0, 8, List.of())),
                0, 0L, List.of());

        CombatActionRequest request = service.chooseAction(state);
        assertEquals("c_hero", request.actorId());
        assertEquals(CombatActionCatalog.BASIC_ATTACK, request.actionId());
        assertEquals(List.of("c_enemy_low"), request.targetIds(), "优先选择合法目标中 HP 最低者");
        assertEquals(request, service.chooseAction(state), "选择必须确定性可复现");
    }

    @Test
    void rejectsEndedOrInactiveCombatWithoutLegalActions() {
        catalog.register(new ActionDef("heal_self", "治疗", ActionTargetMode.SELF,
                List.of(), null, List.of(new Effect.Heal(EffectTarget.SELF, "1d4"))));
        CombatState wounded = new CombatState("enc_1", 1, List.of("c_hero", "c_enemy"), 0,
                List.of(
                        new CombatantState("c_hero", "沈砚", "allies", 4, 10, List.of()),
                        new CombatantState("c_enemy", "敌人", "enemies", 8, 8, List.of())),
                0, 0L, List.of());
        // 攻击评分 100 仍高于治疗 50，伤害优先
        assertEquals(CombatActionCatalog.BASIC_ATTACK, service.chooseAction(wounded).actionId());

        CombatState inactive = new CombatState("enc_1", 1, List.of("c_hero"), 0,
                List.of(new CombatantState("c_hero", "沈砚", "allies", 0, 10, List.of())),
                0, 0L, List.of());
        assertThrows(IllegalStateException.class, () -> service.chooseAction(inactive));
        assertThrows(IllegalArgumentException.class, () -> service.chooseAction(null));
    }
}
