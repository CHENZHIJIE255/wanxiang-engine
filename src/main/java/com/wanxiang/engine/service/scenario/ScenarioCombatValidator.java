package com.wanxiang.engine.service.scenario;

import com.wanxiang.engine.scenario.CombatActionDef;
import com.wanxiang.engine.scenario.ScenarioManifest;
import com.wanxiang.engine.scenario.ValidationCode;
import com.wanxiang.engine.domain.combat.CheckSpec;
import com.wanxiang.engine.service.combat.CombatFormulaTypeChecker;
import com.wanxiang.engine.service.rules.FunctionRegistry;
import com.wanxiang.engine.service.rules.RuleFormulaCompiler;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static com.wanxiang.engine.service.scenario.ScenarioValidationSupport.*;

/** scenario.json combatActions[] 静态校验：结构、引用、检定配置与公式编译/类型检查。 */
final class ScenarioCombatValidator {

    private static final RuleFormulaCompiler FORMULA_COMPILER = new RuleFormulaCompiler();
    private static final FunctionRegistry FUNCTIONS = new FunctionRegistry();
    private static final String PATH = "scenario.json";

    private ScenarioCombatValidator() {
    }

    static void validateCombatActions(ScenarioManifest manifest, Collector c) {
        if (manifest == null || manifest.getCombatActions() == null) return;
        Set<String> ids = new LinkedHashSet<>();
        List<CombatActionDef> actions = manifest.getCombatActions();
        for (int i = 0; i < actions.size(); i++) {
            CombatActionDef def = actions.get(i);
            String base = "combatActions[" + i + "]";
            if (def == null) {
                c.issue(ValidationCode.COMBAT_ACTION_MISSING_ID, PATH, base + ".id",
                        "combatActions contains an empty entry");
                continue;
            }
            String id = trim(def.getId());
            if (checkRequired(c, CombatActionDef.class, "id", def.getId(), PATH, base + ".id",
                    "combat action is missing id")) {
                checkId(c, CombatActionDef.class, "id", id, "combat action", PATH, base + ".id");
                if (!ids.add(id)) {
                    c.issue(ValidationCode.COMBAT_ACTION_DUPLICATE_ID, PATH, base + ".id",
                            "Duplicate combat action ID: " + id);
                }
            }
            String mode = trim(def.getTargetMode());
            if (mode.isEmpty()) mode = "SELF";
            checkAllowedMessage(c, CombatActionDef.class, "targetMode", def.getTargetMode(), "SELF",
                    PATH, base + ".targetMode",
                    "targetMode must be SELF, SINGLE_OPPONENT or ALL_OPPONENTS: " + def.getTargetMode());
            boolean targetAllowed = "SINGLE_OPPONENT".equals(mode);

            if (def.getRequirements() != null) {
                for (int j = 0; j < def.getRequirements().size(); j++) {
                    validateRequirement(def.getRequirements().get(j), base + ".requirements[" + j + "]", c);
                }
            }
            validateCheck(def.getCheck(), base + ".check", c);
            if (!trim(def.getCondition()).isEmpty()) {
                try {
                    CombatFormulaTypeChecker.compileCondition(def.getCondition(), FORMULA_COMPILER, FUNCTIONS, targetAllowed);
                } catch (RuntimeException e) {
                    c.issue(ValidationCode.COMBAT_ACTION_INVALID_FORMULA, PATH, base + ".condition",
                            "Invalid combat action condition: " + e.getMessage());
                }
            }
            if (def.getEffects() != null) {
                for (int j = 0; j < def.getEffects().size(); j++) {
                    validateEffect(def.getEffects().get(j), base + ".effects[" + j + "]", mode, c);
                }
            }
        }
    }

    static void validateUnknownFields(ScenarioManifest manifest, Collector c) {
        if (manifest == null || manifest.getCombatActions() == null) return;
        for (int i = 0; i < manifest.getCombatActions().size(); i++) {
            CombatActionDef def = manifest.getCombatActions().get(i);
            String base = "combatActions[" + i + "]";
            ext(c, base, def);
            if (def == null) continue;
            if (def.getRequirements() != null) {
                for (int j = 0; j < def.getRequirements().size(); j++) {
                    validateRequirementUnknownFields(def.getRequirements().get(j), base + ".requirements[" + j + "]", c);
                }
            }
            ext(c, base + ".check", def.getCheck());
            if (def.getEffects() != null) {
                for (int j = 0; j < def.getEffects().size(); j++) {
                    ext(c, base + ".effects[" + j + "]", def.getEffects().get(j));
                }
            }
        }
    }

    private static void validateRequirementUnknownFields(CombatActionDef.RequirementDef def, String fp, Collector c) {
        ext(c, fp, def);
        if (def == null) return;
        if (def.getRequirements() != null) {
            for (int i = 0; i < def.getRequirements().size(); i++) {
                validateRequirementUnknownFields(def.getRequirements().get(i), fp + ".requirements[" + i + "]", c);
            }
        }
        validateRequirementUnknownFields(def.getRequirement(), fp + ".requirement", c);
    }

    private static void validateRequirement(CombatActionDef.RequirementDef def, String fp, Collector c) {
        if (def == null) {
            c.issue(ValidationCode.COMBAT_ACTION_INVALID_REQUIREMENT, PATH, fp,
                    "combat requirement entry is empty");
            return;
        }
        if (!checkRequired(c, CombatActionDef.RequirementDef.class, "type", def.getType(), PATH, fp + ".type",
                "combat requirement is missing type")) {
            return;
        }
        String type = trim(def.getType()).toUpperCase(Locale.ROOT);
        if (!checkAllowed(c, CombatActionDef.RequirementDef.class, "type", def.getType(), "",
                PATH, fp + ".type", "combat requirement type is invalid: " + def.getType())) {
            return;
        }
        switch (type) {
            case "HAS_STATUS", "LACKS_STATUS" -> {
                if (trim(def.getStatusId()).isEmpty()) {
                    c.issue(ValidationCode.COMBAT_ACTION_INVALID_REQUIREMENT, PATH, fp + ".statusId",
                            type + " requires statusId");
                }
            }
            case "HP_AT_LEAST", "HP_AT_MOST" -> {
                if (def.getHp() == null || def.getHp() < 0) {
                    c.issue(ValidationCode.COMBAT_ACTION_INVALID_REQUIREMENT, PATH, fp + ".hp",
                            type + " requires non-negative hp");
                }
            }
            case "ALL", "ANY" -> {
                if (def.getRequirements() == null || def.getRequirements().isEmpty()) {
                    c.issue(ValidationCode.COMBAT_ACTION_INVALID_REQUIREMENT, PATH, fp + ".requirements",
                            type + " requires a non-empty requirements list");
                } else {
                    for (int i = 0; i < def.getRequirements().size(); i++) {
                        validateRequirement(def.getRequirements().get(i), fp + ".requirements[" + i + "]", c);
                    }
                }
            }
            case "NOT" -> {
                if (def.getRequirement() == null) {
                    c.issue(ValidationCode.COMBAT_ACTION_INVALID_REQUIREMENT, PATH, fp + ".requirement",
                            "NOT requires a requirement");
                } else {
                    validateRequirement(def.getRequirement(), fp + ".requirement", c);
                }
            }
            default -> {
                // checkAllowed 已记录非法枚举
            }
        }
    }

    private static void validateCheck(CombatActionDef.CheckDef def, String fp, Collector c) {
        if (def == null) return;
        if (!checkRequired(c, CombatActionDef.CheckDef.class, "attribute", def.getAttribute(), PATH, fp + ".attribute",
                "combat check is missing attribute")) {
            return;
        }
        if (!checkRequired(c, CombatActionDef.CheckDef.class, "formula", def.getFormula(), PATH, fp + ".formula",
                "combat check is missing formula")) {
            return;
        }
        if (def.getDc() < 0) {
            c.issue(ValidationCode.COMBAT_ACTION_INVALID_CHECK, PATH, fp + ".dc",
                    "combat check dc cannot be negative: " + def.getDc());
        }
        try {
            new CheckSpec(trim(def.getAttribute()), trim(def.getFormula()), def.getDc(), def.getModifier(), def.getReason());
        } catch (RuntimeException e) {
            c.issue(ValidationCode.COMBAT_ACTION_INVALID_CHECK, PATH, fp,
                    "Invalid combat check: " + e.getMessage());
        }
    }

    private static void validateEffect(CombatActionDef.EffectDef def, String fp, String mode, Collector c) {
        if (def == null) {
            c.issue(ValidationCode.COMBAT_ACTION_INVALID_EFFECT, PATH, fp, "combat effect entry is empty");
            return;
        }
        if (!checkRequired(c, CombatActionDef.EffectDef.class, "type", def.getType(), PATH, fp + ".type",
                "combat effect is missing type")) {
            return;
        }
        String type = trim(def.getType()).toUpperCase(Locale.ROOT);
        if (!checkAllowed(c, CombatActionDef.EffectDef.class, "type", def.getType(), "",
                PATH, fp + ".type", "combat effect type is invalid: " + def.getType())) {
            return;
        }
        String targetRaw = trim(def.getTarget());
        String defaultTarget = "HEAL".equals(type) ? "SELF" : "TARGET";
        String target = targetRaw.isEmpty() ? defaultTarget : targetRaw;
        if (!checkAllowed(c, CombatActionDef.EffectDef.class, "target", def.getTarget(), defaultTarget,
                PATH, fp + ".target", "combat effect target is invalid: " + def.getTarget())) {
            target = defaultTarget;
        }
        switch (type) {
            case "DAMAGE", "HEAL" -> {
                if (trim(def.getFormula()).isEmpty()) {
                    c.issue(ValidationCode.COMBAT_ACTION_INVALID_FORMULA, PATH, fp + ".formula",
                            type + " requires formula");
                } else {
                    boolean targetAllowed = "TARGET".equals(target) && !"SELF".equals(mode);
                    try {
                        CombatFormulaTypeChecker.compileNumeric(def.getFormula(), FORMULA_COMPILER, FUNCTIONS, targetAllowed);
                    } catch (RuntimeException e) {
                        c.issue(ValidationCode.COMBAT_ACTION_INVALID_FORMULA, PATH, fp + ".formula",
                                "Invalid combat effect formula: " + e.getMessage());
                    }
                }
            }
            case "ADD_STATUS", "REMOVE_STATUS" -> {
                if (trim(def.getStatusId()).isEmpty()) {
                    c.issue(ValidationCode.COMBAT_ACTION_INVALID_EFFECT, PATH, fp + ".statusId",
                            type + " requires statusId");
                }
            }
            default -> {
                // checkAllowed 已记录非法枚举
            }
        }
    }
}
