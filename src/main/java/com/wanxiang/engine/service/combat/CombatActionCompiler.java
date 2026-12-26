package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.combat.ActionDef;
import com.wanxiang.engine.domain.combat.ActionTargetMode;
import com.wanxiang.engine.domain.combat.CheckSpec;
import com.wanxiang.engine.domain.combat.Effect;
import com.wanxiang.engine.domain.combat.EffectTarget;
import com.wanxiang.engine.domain.combat.Requirement;
import com.wanxiang.engine.domain.rules.FormulaAst;
import com.wanxiang.engine.scenario.CombatActionDef;
import com.wanxiang.engine.service.rules.FunctionRegistry;
import com.wanxiang.engine.service.rules.RuleFormulaCompiler;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 将 scenario.json combatActions[] 编译为运行时 ActionDef（公式预编译/类型校验并写入编译器缓存）。 */
@Service
@RequiredArgsConstructor
public class CombatActionCompiler {

    private final RuleFormulaCompiler formulaCompiler;
    private final FunctionRegistry functions;

    public ActionDef compile(CombatActionDef def) {
        if (def == null) throw new IllegalArgumentException("Combat action definition is required");
        String id = text(def.getId());
        if (id.isBlank()) throw new IllegalArgumentException("Combat action id is required");
        ActionTargetMode mode = parseTargetMode(def.getTargetMode());
        List<Requirement> requirements = new ArrayList<>();
        if (def.getRequirements() != null) {
            for (CombatActionDef.RequirementDef requirement : def.getRequirements()) {
                requirements.add(compileRequirement(requirement));
            }
        }
        CheckSpec check = compileCheck(def.getCheck());
        List<Effect> effects = new ArrayList<>();
        if (def.getEffects() != null) {
            for (CombatActionDef.EffectDef effect : def.getEffects()) {
                effects.add(compileEffect(effect, mode));
            }
        }
        FormulaAst condition = CombatFormulaTypeChecker.compileCondition(
                def.getCondition(), formulaCompiler, functions, mode == ActionTargetMode.SINGLE_OPPONENT);
        return new ActionDef(id, def.getName(), mode, requirements, check, effects, condition);
    }

    private ActionTargetMode parseTargetMode(String raw) {
        String value = text(raw);
        if (value.isBlank()) return ActionTargetMode.SELF;
        try {
            return ActionTargetMode.valueOf(value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid targetMode: " + raw);
        }
    }

    private Requirement compileRequirement(CombatActionDef.RequirementDef def) {
        if (def == null) throw new IllegalArgumentException("Combat requirement is required");
        String type = text(def.getType()).toUpperCase(Locale.ROOT);
        return switch (type) {
            case "HAS_STATUS" -> new Requirement.HasStatus(text(def.getStatusId()));
            case "LACKS_STATUS" -> new Requirement.LacksStatus(text(def.getStatusId()));
            case "HP_AT_LEAST" -> new Requirement.HpAtLeast(requireHp(def.getHp(), type));
            case "HP_AT_MOST" -> new Requirement.HpAtMost(requireHp(def.getHp(), type));
            case "ALL" -> new Requirement.AllOf(compileRequirements(def.getRequirements(), true));
            case "ANY" -> new Requirement.AnyOf(compileRequirements(def.getRequirements(), true));
            case "NOT" -> new Requirement.Not(compileRequirement(def.getRequirement()));
            default -> throw new IllegalArgumentException("Invalid requirement type: " + def.getType());
        };
    }

    private List<Requirement> compileRequirements(List<CombatActionDef.RequirementDef> defs, boolean requireNonEmpty) {
        if (defs == null || defs.isEmpty()) {
            if (requireNonEmpty) throw new IllegalArgumentException("Combinator requirements cannot be empty");
            return List.of();
        }
        List<Requirement> out = new ArrayList<>();
        for (CombatActionDef.RequirementDef def : defs) out.add(compileRequirement(def));
        return out;
    }

    private int requireHp(Integer hp, String type) {
        if (hp == null || hp < 0) throw new IllegalArgumentException(type + " requires non-negative hp");
        return hp;
    }

    private CheckSpec compileCheck(CombatActionDef.CheckDef def) {
        if (def == null) return null;
        int dc = def.getDc();
        if (dc < 0) throw new IllegalArgumentException("Check dc cannot be negative");
        return new CheckSpec(text(def.getAttribute()), text(def.getFormula()), dc, def.getModifier(), def.getReason());
    }

    private Effect compileEffect(CombatActionDef.EffectDef def, ActionTargetMode mode) {
        if (def == null) throw new IllegalArgumentException("Combat effect is required");
        String type = text(def.getType()).toUpperCase(Locale.ROOT);
        EffectTarget defaultTarget = "HEAL".equals(type) ? EffectTarget.SELF : EffectTarget.TARGET;
        EffectTarget target = parseEffectTarget(def.getTarget(), defaultTarget);
        return switch (type) {
            case "DAMAGE" -> {
                compileEffectFormula(def.getFormula(), mode, target);
                yield new Effect.Damage(target, text(def.getFormula()));
            }
            case "HEAL" -> {
                compileEffectFormula(def.getFormula(), mode, target);
                yield new Effect.Heal(target, text(def.getFormula()));
            }
            case "ADD_STATUS" -> new Effect.AddStatus(target, text(def.getStatusId()));
            case "REMOVE_STATUS" -> new Effect.RemoveStatus(target, text(def.getStatusId()));
            default -> throw new IllegalArgumentException("Invalid effect type: " + def.getType());
        };
    }

    private void compileEffectFormula(String formula, ActionTargetMode mode, EffectTarget target) {
        boolean targetAllowed = target == EffectTarget.TARGET && mode != ActionTargetMode.SELF;
        CombatFormulaTypeChecker.compileNumeric(formula, formulaCompiler, functions, targetAllowed);
    }

    private EffectTarget parseEffectTarget(String raw, EffectTarget defaultTarget) {
        String value = text(raw);
        if (value.isBlank()) return defaultTarget;
        try {
            return EffectTarget.valueOf(value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid effect target: " + raw);
        }
    }

    private static String text(String value) {
        return value == null ? "" : value.trim();
    }
}
