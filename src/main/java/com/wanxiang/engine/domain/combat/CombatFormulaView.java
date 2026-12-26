package com.wanxiang.engine.domain.combat;

/** 一次公式求值的不可变战斗上下文快照。 */
public record CombatFormulaView(
        CombatantView self,
        CombatantView target,
        String encounterId,
        int roundNo
) {
    public CombatFormulaView {
        if (self == null) throw new IllegalArgumentException("Combat formula self view is required");
        encounterId = encounterId == null ? "" : encounterId.trim();
        if (roundNo < 0) throw new IllegalArgumentException("roundNo cannot be negative");
    }
}
