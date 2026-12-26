package com.wanxiang.engine.domain.combat;

import java.util.List;

/** 当前回合行动者与全部合法行动选项（供前端/LLM 选择，引擎仍会在提交时二次校验）。 */
public record CombatLegalActions(String actorId, List<CombatLegalAction> actions) {
    public CombatLegalActions {
        actorId = actorId == null ? "" : actorId.trim();
        actions = actions == null ? List.of() : List.copyOf(actions);
    }
}
