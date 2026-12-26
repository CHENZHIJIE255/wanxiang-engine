package com.wanxiang.engine.domain.combat;

import java.util.ArrayList;
import java.util.List;

/** 已确认行动意图：角色提交、引擎校验合法后记录的动作/目标/可选理由。 */
public record CombatIntent(
        String actionId,
        String actionName,
        List<String> targetIds,
        String reason
) {
    public CombatIntent {
        if (actionId == null || actionId.isBlank()) throw new IllegalArgumentException("actionId is required");
        actionId = actionId.trim();
        if (actionName == null || actionName.isBlank()) actionName = actionId;
        else actionName = actionName.trim();
        List<String> targets = new ArrayList<>();
        if (targetIds != null) {
            for (String id : targetIds) {
                if (id != null && !id.isBlank()) targets.add(id.trim());
            }
        }
        targetIds = List.copyOf(targets);
        reason = reason == null ? "" : reason.trim();
        if (reason.length() > 240) reason = reason.substring(0, 240);
    }
}
