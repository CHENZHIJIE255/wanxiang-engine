package com.wanxiang.engine.domain.combat;

import java.util.ArrayList;
import java.util.List;

/** 玩家/AI 提交的行动意图；只包含动作/目标/可选理由，不包含骰点、伤害或结算结果。 */
public record CombatActionRequest(String actorId, String actionId, List<String> targetIds, String reason) {
    public CombatActionRequest(String actorId, String actionId, List<String> targetIds) {
        this(actorId, actionId, targetIds, "");
    }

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
        reason = reason == null ? "" : reason.trim();
        if (reason.length() > 240) reason = reason.substring(0, 240);
    }
}
