package com.wanxiang.engine.domain.combat;

import java.util.ArrayList;
import java.util.List;

/** 玩家/AI 提交的行动选择；只包含选择，不包含骰点、伤害或结算结果。 */
public record CombatActionRequest(String actorId, String actionId, List<String> targetIds) {
    public CombatActionRequest {
        if (actorId == null || actorId.isBlank()) throw new IllegalArgumentException("actorId is required");
        actorId = actorId.trim();
        if (actionId == null || actionId.isBlank()) throw new IllegalArgumentException("actionId is required");
        actionId = actionId.trim();
        List<String> normalized = new ArrayList<>();
        if (targetIds != null) {
            for (String id : targetIds) {
                if (id != null && !id.isBlank()) normalized.add(id.trim());
            }
        }
        targetIds = List.copyOf(normalized);
    }
}
