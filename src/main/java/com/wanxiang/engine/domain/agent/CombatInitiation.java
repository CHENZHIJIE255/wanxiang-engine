package com.wanxiang.engine.domain.agent;

import java.util.ArrayList;
import java.util.List;

/** 角色 Agent 发起的战斗提案（发起者固定为该角色，引擎再解析目标并校验在场/可感知/可行动）。 */
public record CombatInitiation(
        List<String> targets,
        List<String> initiatorAllyIds,
        List<String> targetAllyIds,
        String reason
) {
    public CombatInitiation {
        targets = normalize(targets);
        initiatorAllyIds = normalize(initiatorAllyIds);
        targetAllyIds = normalize(targetAllyIds);
        if (targets.isEmpty()) throw new IllegalArgumentException("At least one target is required");
        reason = reason == null ? "" : reason.trim();
    }

    private static List<String> normalize(List<String> values) {
        if (values == null || values.isEmpty()) return List.of();
        List<String> out = new ArrayList<>();
        for (String value : values) {
            if (value == null || value.isBlank()) continue;
            String id = value.trim();
            if (!out.contains(id)) out.add(id);
        }
        return List.copyOf(out);
    }
}
