package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.combat.CombatFormulaView;
import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.domain.combat.CombatantState;
import com.wanxiang.engine.domain.combat.CombatantView;
import org.springframework.stereotype.Component;

/** 从 CombatState 构建当前行动者的只读公式上下文快照。 */
@Component
public class CombatFormulaContextFactory {

    public CombatFormulaContext forAction(CombatState state, String actorId, String targetId) {
        if (state == null) throw new IllegalArgumentException("Combat state is required");
        CombatantState self = state.combatant(actorId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown combat actor: " + actorId));
        CombatantState target = targetId == null || targetId.isBlank()
                ? null : state.combatant(targetId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown combat target: " + targetId));
        CombatFormulaView view = new CombatFormulaView(
                CombatantView.from(self),
                target == null ? null : CombatantView.from(target),
                state.encounterId(),
                state.roundNo());
        return new CombatFormulaContext(view);
    }
}
