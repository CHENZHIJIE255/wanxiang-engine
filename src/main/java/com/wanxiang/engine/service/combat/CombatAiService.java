package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.combat.ActionDef;
import com.wanxiang.engine.domain.combat.ActionTargetMode;
import com.wanxiang.engine.domain.combat.CombatActionRequest;
import com.wanxiang.engine.domain.combat.CombatLegalAction;
import com.wanxiang.engine.domain.combat.CombatLegalActions;
import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.domain.combat.CombatantState;
import com.wanxiang.engine.domain.combat.Effect;
import com.wanxiang.engine.domain.state.SaveState;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;

/**
 * AI 行动选择：可选 LLM 只能在引擎枚举的合法动作/合法目标中选；失败/非法自动回退确定性选择。
 * 不出骰、不算伤害、不修改状态；提交仍由 CombatActionResolver 二次硬校验。
 */
@Service
public class CombatAiService {

    private final CombatActionCatalog catalog;
    private final CombatActionResolver actionResolver;
    private final CombatActionLlmSelector llmSelector;

    @Autowired
    public CombatAiService(CombatActionCatalog catalog, CombatActionResolver actionResolver,
                           CombatActionLlmSelector llmSelector) {
        this.catalog = catalog;
        this.actionResolver = actionResolver;
        this.llmSelector = llmSelector;
    }

    public CombatAiService(CombatActionCatalog catalog, CombatActionResolver actionResolver) {
        this(catalog, actionResolver, null);
    }

    /** 带 LLM 可选增强的行动选择（需在事务外调用）；非合法输出自动回退确定性选择。 */
    public CombatActionRequest chooseAction(SaveState save, CombatState state) {
        if (llmSelector != null) {
            CombatLegalActions legal = new CombatLegalActions(activeActorId(state), actionResolver.legalActions(state));
            var selected = llmSelector.choose(save, state, legal);
            if (selected.isPresent()) return selected.get();
        }
        return chooseAction(state);
    }

    public String activeActorId(CombatState state) {
        if (state == null || state.turnOrder().isEmpty()) return "";
        return state.turnOrder().get(state.activeTurnIndex());
    }

    public CombatActionRequest chooseAction(CombatState state) {
        if (state == null) throw new IllegalArgumentException("Combat state is required");
        List<CombatLegalAction> legal = actionResolver.legalActions(state);
        if (legal.isEmpty()) {
            throw new IllegalStateException("No legal combat action available for active combatant");
        }
        CombatantState actor = activeActor(state);
        CombatLegalAction best = null;
        int bestScore = Integer.MIN_VALUE;
        for (CombatLegalAction option : legal) {
            int score = score(option, actor);
            if (score > bestScore) {
                bestScore = score;
                best = option;
            }
        }
        if (best == null) throw new IllegalStateException("No legal combat action available for active combatant");
        return toRequest(state, actor.actorId(), best);
    }

    private int score(CombatLegalAction option, CombatantState actor) {
        ActionDef def = catalog.find(option.actionId()).orElse(null);
        if (def == null) return 0;
        int score = 0;
        for (Effect effect : def.effects()) {
            if (effect instanceof Effect.Damage) score += 100;
            else if (effect instanceof Effect.Heal) {
                score += actor.currentHp() < actor.maxHp() ? 50 : 1;
            } else if (effect instanceof Effect.AddStatus) {
                score += 10;
            }
        }
        if (option.targetMode() == ActionTargetMode.SINGLE_OPPONENT) {
            score += 5; // 同为伤害类时优先主动进攻而非纯自保
        }
        return score;
    }

    private CombatActionRequest toRequest(CombatState state, String actorId, CombatLegalAction option) {
        if (option.targetMode() != ActionTargetMode.SINGLE_OPPONENT) {
            return new CombatActionRequest(actorId, option.actionId(), List.of());
        }
        String targetId = option.legalTargetIds().stream()
                .min(Comparator.comparingInt((String id) -> hpOf(state, id))
                        .thenComparingInt(id -> turnIndex(state, id))
                        .thenComparing(Comparator.naturalOrder()))
                .orElseThrow(() -> new IllegalStateException("No legal target for action: " + option.actionId()));
        return new CombatActionRequest(actorId, option.actionId(), List.of(targetId));
    }

    private CombatantState activeActor(CombatState state) {
        if (state.turnOrder().isEmpty()) throw new IllegalStateException("Combat turn order is empty");
        String actorId = state.turnOrder().get(state.activeTurnIndex());
        return state.combatant(actorId)
                .orElseThrow(() -> new IllegalStateException("Active combatant is missing: " + actorId));
    }

    private int hpOf(CombatState state, String actorId) {
        return state.combatant(actorId).map(CombatantState::currentHp).orElse(Integer.MAX_VALUE);
    }

    private int turnIndex(CombatState state, String actorId) {
        int index = state.turnOrder().indexOf(actorId);
        return index < 0 ? Integer.MAX_VALUE : index;
    }
}
