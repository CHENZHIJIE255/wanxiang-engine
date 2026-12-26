package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.combat.ActionDef;
import com.wanxiang.engine.domain.combat.ActionTargetMode;
import com.wanxiang.engine.domain.combat.AddStatusCommand;
import com.wanxiang.engine.domain.combat.AdvanceTurnCommand;
import com.wanxiang.engine.domain.combat.CombatActionRequest;
import com.wanxiang.engine.domain.combat.CombatCheckOutcome;
import com.wanxiang.engine.domain.combat.CombatEndEvaluator;
import com.wanxiang.engine.domain.combat.CombatIntent;
import com.wanxiang.engine.domain.combat.CombatLegalAction;
import com.wanxiang.engine.domain.combat.CombatLogKind;
import com.wanxiang.engine.domain.combat.CombatLogEntry;
import com.wanxiang.engine.domain.combat.CombatLogKind;
import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.domain.combat.CombatStateMachine;
import com.wanxiang.engine.domain.combat.CombatVitals;
import com.wanxiang.engine.domain.combat.CombatantState;
import com.wanxiang.engine.domain.combat.DamageCommand;
import com.wanxiang.engine.domain.combat.Effect;
import com.wanxiang.engine.domain.combat.EffectTarget;
import com.wanxiang.engine.domain.combat.HealCommand;
import com.wanxiang.engine.domain.combat.RemoveStatusCommand;
import com.wanxiang.engine.domain.combat.Requirement;
import com.wanxiang.engine.domain.rules.CheckResult;
import com.wanxiang.engine.domain.rules.FormulaAst;
import com.wanxiang.engine.domain.rules.FormulaValue;
import com.wanxiang.engine.service.rules.CheckService;
import com.wanxiang.engine.service.rules.FormulaEvaluator;
import com.wanxiang.engine.service.rules.RuleFormulaCompiler;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/** 行动解析器：校验当前行动者/目标/condition/requirements，调用服务端检定，纯状态机应用效果。 */
@Service
@RequiredArgsConstructor
public class CombatActionResolver {

    private final CombatActionCatalog catalog;
    private final CheckService checkService;
    private final FormulaEvaluator formulaEvaluator;
    private final CombatFormulaContextFactory contextFactory;
    private final RuleFormulaCompiler formulaCompiler;

    public CombatResolution resolve(CombatState state, CombatActionRequest request) {
        if (state == null) throw new IllegalArgumentException("Combat state is required");
        if (request == null) throw new IllegalArgumentException("Combat action request is required");
        if (state.turnOrder().isEmpty()) throw new IllegalStateException("Combat turn order is empty");
        String activeActorId = state.turnOrder().get(state.activeTurnIndex());
        if (!activeActorId.equals(request.actorId())) {
            throw new IllegalStateException("Not active combatant: expected=" + activeActorId
                    + ", got=" + request.actorId());
        }
        CombatantState actor = state.combatant(request.actorId())
                .orElseThrow(() -> new IllegalStateException("Active combatant is missing from combatants: " + request.actorId()));
        ActionDef action = catalog.find(request.actionId())
                .orElseThrow(() -> new IllegalArgumentException("Unknown combat action: " + request.actionId()));
        if (!meets(actor, action.requirements())) {
            throw new IllegalStateException("Action requirements not met: " + action.id());
        }

        List<String> targets = resolveTargets(state, actor, action.targetMode(), request.targetIds());
        if (action.condition() != null) {
            String targetId = targets.size() == 1 ? targets.get(0) : null;
            CombatFormulaContext context = contextFactory.forAction(state, actor.actorId(), targetId);
            if (!formulaEvaluator.evaluateBoolean(action.condition(), context)) {
                throw new IllegalStateException("Action condition not met: " + action.id());
            }
        }
        CombatIntent intent = new CombatIntent(action.id(), action.name(), targets, request.reason());
        CombatState next = state.appendLog(new CombatLogEntry(
                state.roundNo(), CombatLogKind.ACTION, actor.actorId(), String.join(",", targets), 0, action.id(),
                CombatVitals.of(actor), null, intent, null));
        List<CheckResult> checks = new ArrayList<>();
        boolean success = true;
        if (action.check() != null) {
            var spec = action.check();
            CheckResult result = checkService.check(actor.actorId(), spec.attribute(), spec.formula(),
                    spec.dc(), spec.modifier(), spec.reason());
            checks.add(result);
            success = result.success();
            String detail = "formula=" + result.formula() + " rolls=" + result.rolls() + " total=" + result.total()
                    + " dc=" + result.dc() + " success=" + result.success() + " margin=" + result.margin();
            next = next.appendLog(new CombatLogEntry(state.roundNo(), CombatLogKind.CHECK, actor.actorId(),
                    String.join(",", targets), result.margin(), detail,
                    CombatVitals.of(actor), null, intent,
                    new CombatCheckOutcome(result.attribute(), result.success(), result.total(), result.dc(), result.margin())));
        }
        if (success) {
            next = applyEffects(next, actor, targets, action.effects());
        }
        next = CombatStateMachine.apply(next, new AdvanceTurnCommand());
        return new CombatResolution(next, checks);
    }

    private CombatState applyEffects(CombatState state, CombatantState actor, List<String> targets, List<Effect> effects) {
        CombatState next = state;
        for (Effect effect : effects) {
            if (effect instanceof Effect.Damage d) {
                for (String targetId : effectTargets(d.target(), actor.actorId(), targets)) {
                    int amount = evaluateAmount(next, actor.actorId(), targetId, d.formula(), "damage");
                    if (amount > 0) {
                        next = CombatStateMachine.apply(next, new DamageCommand(actor.actorId(), targetId, amount));
                    }
                }
            } else if (effect instanceof Effect.Heal h) {
                for (String targetId : effectTargets(h.target(), actor.actorId(), targets)) {
                    int amount = evaluateAmount(next, actor.actorId(), targetId, h.formula(), "heal");
                    if (amount > 0) {
                        next = CombatStateMachine.apply(next, new HealCommand(actor.actorId(), targetId, amount));
                    }
                }
            } else if (effect instanceof Effect.AddStatus a) {
                for (String targetId : effectTargets(a.target(), actor.actorId(), targets)) {
                    next = CombatStateMachine.apply(next, new AddStatusCommand(actor.actorId(), targetId, a.statusId()));
                }
            } else if (effect instanceof Effect.RemoveStatus r) {
                for (String targetId : effectTargets(r.target(), actor.actorId(), targets)) {
                    next = CombatStateMachine.apply(next, new RemoveStatusCommand(actor.actorId(), targetId, r.statusId()));
                }
            }
        }
        return next;
    }

    private List<String> resolveTargets(CombatState state, CombatantState actor,
                                        ActionTargetMode mode, List<String> requested) {
        if (mode == ActionTargetMode.SELF) {
            if (!requested.isEmpty() && !(requested.size() == 1 && actor.actorId().equals(requested.get(0)))) {
                throw new IllegalArgumentException("SELF action cannot target other actors");
            }
            return List.of(actor.actorId());
        }
        if (mode == ActionTargetMode.SINGLE_OPPONENT) {
            if (requested.size() != 1) throw new IllegalArgumentException("Action requires exactly one target");
            String targetId = requested.get(0);
            if (targetId.equals(actor.actorId())) throw new IllegalArgumentException("Cannot target self");
            CombatantState target = state.combatant(targetId)
                    .orElseThrow(() -> new IllegalArgumentException("Unknown target: " + targetId));
            requireOpponent(actor, target);
            if (!CombatEndEvaluator.isActive(target)) {
                throw new IllegalArgumentException("Target is not active: " + targetId);
            }
            return List.of(targetId);
        }
        if (mode == ActionTargetMode.ALL_OPPONENTS) {
            if (!requested.isEmpty()) throw new IllegalArgumentException("ALL_OPPONENTS action cannot specify targets");
            List<String> targets = activeOpponents(state, actor);
            if (targets.isEmpty()) throw new IllegalArgumentException("No legal opponents in encounter");
            return targets;
        }
        throw new IllegalArgumentException("Unsupported target mode: " + mode);
    }

    /** 枚举当前行动者的全部合法行动与合法目标；条件按候选目标逐一判定，引擎提交时仍会硬校验。 */
    public List<CombatLegalAction> legalActions(CombatState state) {
        if (state == null || state.turnOrder().isEmpty() || CombatEndEvaluator.isEnded(state)) return List.of();
        String activeActorId = state.turnOrder().get(state.activeTurnIndex());
        CombatantState actor = state.combatant(activeActorId).orElse(null);
        if (actor == null || !CombatEndEvaluator.isActive(actor)) return List.of();
        List<CombatLegalAction> out = new ArrayList<>();
        for (ActionDef action : catalog.all()) {
            if (!meets(actor, action.requirements())) continue;
            if (action.targetMode() == ActionTargetMode.SELF) {
                if (conditionMet(state, actor.actorId(), actor.actorId(), action.condition())) {
                    out.add(new CombatLegalAction(action.id(), action.name(), action.targetMode(), List.of()));
                }
                continue;
            }
            List<String> opponents = activeOpponents(state, actor);
            if (action.targetMode() == ActionTargetMode.SINGLE_OPPONENT) {
                List<String> legalTargets = new ArrayList<>();
                for (String targetId : opponents) {
                    if (conditionMet(state, actor.actorId(), targetId, action.condition())) {
                        legalTargets.add(targetId);
                    }
                }
                if (!legalTargets.isEmpty()) {
                    out.add(new CombatLegalAction(action.id(), action.name(), action.targetMode(), legalTargets));
                }
                continue;
            }
            if (action.targetMode() == ActionTargetMode.ALL_OPPONENTS && !opponents.isEmpty()
                    && conditionMet(state, actor.actorId(), null, action.condition())) {
                out.add(new CombatLegalAction(action.id(), action.name(), action.targetMode(), opponents));
            }
        }
        return List.copyOf(out);
    }

    private List<String> activeOpponents(CombatState state, CombatantState actor) {
        List<String> targets = new ArrayList<>();
        for (CombatantState c : state.combatants()) {
            if (c != null && !c.actorId().equals(actor.actorId()) && !sameSide(actor, c)
                    && CombatEndEvaluator.isActive(c)) {
                targets.add(c.actorId());
            }
        }
        return targets;
    }

    private boolean conditionMet(CombatState state, String actorId, String targetId, FormulaAst condition) {
        if (condition == null) return true;
        try {
            CombatFormulaContext context = contextFactory.forAction(state, actorId, targetId);
            return formulaEvaluator.evaluateBoolean(condition, context);
        } catch (IllegalArgumentException | IllegalStateException e) {
            return false;
        }
    }

    private void requireOpponent(CombatantState actor, CombatantState target) {
        if (sameSide(actor, target)) {
            throw new IllegalArgumentException("Cannot target same-side combatant");
        }
    }

    private boolean sameSide(CombatantState a, CombatantState b) {
        return a.side().equals(b.side());
    }

    private List<String> effectTargets(EffectTarget target, String actorId, List<String> selectedTargets) {
        if (target == EffectTarget.SELF) return List.of(actorId);
        return selectedTargets;
    }

    private int evaluateAmount(CombatState state, String actorId, String targetId, String formula, String label) {
        FormulaAst ast = formulaCompiler.parse(formula);
        String boundTarget = targetId.equals(actorId) ? null : targetId;
        CombatFormulaContext context = contextFactory.forAction(state, actorId, boundTarget);
        FormulaValue value = formulaEvaluator.evaluate(ast, context);
        if (value instanceof FormulaValue.IntValue i) return i.value();
        if (value instanceof FormulaValue.FloatValue f) return (int) Math.round(f.value());
        throw new IllegalArgumentException(label + " formula must return a number, got " + value.type());
    }

    private boolean meets(CombatantState actor, List<Requirement> requirements) {
        if (requirements == null) return true;
        for (Requirement requirement : requirements) {
            if (requirement != null && !meets(actor, requirement)) return false;
        }
        return true;
    }

    private boolean meets(CombatantState actor, Requirement requirement) {
        if (requirement instanceof Requirement.HasStatus r) return actor.statusIds().contains(r.statusId());
        if (requirement instanceof Requirement.LacksStatus r) return !actor.statusIds().contains(r.statusId());
        if (requirement instanceof Requirement.HpAtLeast r) return actor.currentHp() >= r.hp();
        if (requirement instanceof Requirement.HpAtMost r) return actor.currentHp() <= r.hp();
        if (requirement instanceof Requirement.AllOf r) return meets(actor, r.requirements());
        if (requirement instanceof Requirement.AnyOf r) {
            if (r.requirements().isEmpty()) return false;
            for (Requirement item : r.requirements()) if (item != null && meets(actor, item)) return true;
            return false;
        }
        if (requirement instanceof Requirement.Not r) return !meets(actor, r.requirement());
        return false;
    }
}
