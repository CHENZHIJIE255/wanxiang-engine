package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.domain.rules.CheckResult;

import java.util.List;

/** 行动解析结果：新战斗状态与本次产生的检定结果（提交时写入 checkLog）。 */
public record CombatResolution(CombatState state, List<CheckResult> checks) {
    public CombatResolution {
        if (state == null) throw new IllegalArgumentException("Combat state is required");
        checks = checks == null ? List.of() : List.copyOf(checks);
    }
}
