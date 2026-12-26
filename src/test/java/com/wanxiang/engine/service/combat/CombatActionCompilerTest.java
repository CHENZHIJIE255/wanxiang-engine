package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.combat.ActionDef;
import com.wanxiang.engine.domain.combat.ActionTargetMode;
import com.wanxiang.engine.domain.combat.Effect;
import com.wanxiang.engine.domain.combat.EffectTarget;
import com.wanxiang.engine.domain.combat.Requirement;
import com.wanxiang.engine.scenario.CombatActionDef;
import com.wanxiang.engine.service.rules.FunctionRegistry;
import com.wanxiang.engine.service.rules.RuleFormulaCompiler;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CombatActionCompilerTest {

    private final RuleFormulaCompiler formulas = new RuleFormulaCompiler();
    private final FunctionRegistry functions = new FunctionRegistry();
    private final CombatActionCompiler compiler = new CombatActionCompiler(formulas, functions);

    private static CombatActionDef.RequirementDef req(String type) {
        CombatActionDef.RequirementDef r = new CombatActionDef.RequirementDef();
        r.setType(type);
        return r;
    }

    private static CombatActionDef.EffectDef effect(String type) {
        CombatActionDef.EffectDef e = new CombatActionDef.EffectDef();
        e.setType(type);
        return e;
    }

    private static CombatActionDef action(String id, String targetMode) {
        CombatActionDef a = new CombatActionDef();
        a.setId(id);
        a.setTargetMode(targetMode);
        return a;
    }

    @Test
    void compilesScenarioActionWithRequirementsCheckEffectsAndFormulaCache() {
        CombatActionDef def = action("power_strike", "SINGLE_OPPONENT");
        def.setName("重击");
        CombatActionDef.RequirementDef all = req("ALL");
        CombatActionDef.RequirementDef hasStatus = req("HAS_STATUS");
        hasStatus.setStatusId("focused");
        CombatActionDef.RequirementDef not = req("NOT");
        CombatActionDef.RequirementDef hp = req("HP_AT_MOST");
        hp.setHp(10);
        not.setRequirement(hp);
        all.setRequirements(List.of(hasStatus, not));
        def.setRequirements(List.of(all));
        def.setCondition("all(hp > 0, target.hp < 20, hasStatus(\"focused\"))");
        CombatActionDef.CheckDef check = new CombatActionDef.CheckDef();
        check.setAttribute("attack");
        check.setFormula("1d20+2");
        check.setDc(14);
        check.setModifier(1);
        check.setReason("power strike");
        def.setCheck(check);
        CombatActionDef.EffectDef damage = effect("DAMAGE");
        damage.setTarget("TARGET");
        damage.setFormula("(1d6 + magical) * 2");
        def.setEffects(List.of(damage));

        ActionDef compiled = compiler.compile(def);
        assertEquals("power_strike", compiled.id());
        assertEquals("重击", compiled.name());
        assertEquals(ActionTargetMode.SINGLE_OPPONENT, compiled.targetMode());
        assertInstanceOf(Requirement.AllOf.class, compiled.requirements().get(0));
        Requirement.AllOf allReq = (Requirement.AllOf) compiled.requirements().get(0);
        assertInstanceOf(Requirement.HasStatus.class, allReq.requirements().get(0));
        assertInstanceOf(Requirement.Not.class, allReq.requirements().get(1));
        assertEquals(14, compiled.check().dc());
        assertEquals(1, compiled.check().modifier());
        assertNotNull(compiled.condition());
        Effect.Damage compiledDamage = assertInstanceOf(Effect.Damage.class, compiled.effects().get(0));
        assertEquals(EffectTarget.TARGET, compiledDamage.target());
        assertEquals("(1d6 + magical) * 2", compiledDamage.formula());
        assertSame(formulas.parse("(1d6 + magical) * 2"), formulas.parse("(1d6 + magical) * 2"),
                "装载时编译后公式应命中缓存");
    }

    @Test
    void rejectsInvalidFormulasVariablesAndTargetsAtCompileTime() {
        CombatActionDef diceCondition = action("dice_condition", "SINGLE_OPPONENT");
        diceCondition.setCondition("hp > 1d6");
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(diceCondition),
                "条件中不允许骰子，避免合法动作枚举出现随机结果");

        CombatActionDef unknownFunction = action("unknown_fn", "SINGLE_OPPONENT");
        unknownFunction.setEffects(List.of(effect("DAMAGE", "roll()")));
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(unknownFunction));

        CombatActionDef targetOnSelf = action("self_target", "SELF");
        targetOnSelf.setEffects(List.of(effect("DAMAGE", "target.hp")));
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(targetOnSelf),
                "SELF 行动不能绑定 target.*");

        CombatActionDef unknownVarPath = action("bad_path", "SINGLE_OPPONENT");
        unknownVarPath.setCondition("foo.bar > 1");
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(unknownVarPath));

        CombatActionDef badMode = action("bad_mode", "NOPE");
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(badMode));

        CombatActionDef emptyAll = action("empty_all", "SINGLE_OPPONENT");
        CombatActionDef.RequirementDef all = req("ALL");
        emptyAll.setRequirements(List.of(all));
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(emptyAll));

        CombatActionDef badCheck = action("bad_check", "SINGLE_OPPONENT");
        CombatActionDef.CheckDef check = new CombatActionDef.CheckDef();
        check.setAttribute("attack");
        check.setFormula("not-a-dice");
        badCheck.setCheck(check);
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(badCheck));

        CombatActionDef missingEffectData = action("missing_status", "SINGLE_OPPONENT");
        missingEffectData.setEffects(List.of(effect("ADD_STATUS", null)));
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(missingEffectData));

        CombatActionDef badType = action("bad_effect", "SINGLE_OPPONENT");
        badType.setEffects(List.of(effect("TELEPORT", null)));
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(badType));
    }

    @Test
    void catalogReloadsScenarioActionsWithoutLeakingPreviousScenario() {
        CombatActionCatalog catalog = new CombatActionCatalog();
        ActionDef custom = compiler.compile(action("slash", "SINGLE_OPPONENT"));
        catalog.loadScenarioActions(List.of(custom));
        assertTrue(catalog.find("slash").isPresent());
        assertTrue(catalog.find(CombatActionCatalog.BASIC_ATTACK).isPresent());

        catalog.loadScenarioActions(List.of());
        assertTrue(catalog.find("slash").isEmpty(), "切换/重载剧本应清掉旧剧本动作");
        assertTrue(catalog.find(CombatActionCatalog.BASIC_ATTACK).isPresent());
        assertTrue(catalog.find(CombatActionCatalog.DEFEND).isPresent());
    }

    private static CombatActionDef.EffectDef effect(String type, String formula) {
        CombatActionDef.EffectDef e = effect(type);
        e.setFormula(formula);
        return e;
    }
}
