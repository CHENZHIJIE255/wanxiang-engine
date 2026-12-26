package com.wanxiang.engine.domain.combat;

import java.util.ArrayList;
import java.util.List;

/** 战斗动作发生时的角色生命/状态快照（用于日志、事件和 AI 记忆还原决策情境）。 */
public record CombatVitals(int currentHp, int maxHp, List<String> statusIds) {

    public CombatVitals {
        if (maxHp < 1) throw new IllegalArgumentException("maxHp must be positive");
        if (currentHp < 0) throw new IllegalArgumentException("currentHp cannot be negative");
        if (currentHp > maxHp) throw new IllegalArgumentException("currentHp cannot exceed maxHp");
        statusIds = copyStatuses(statusIds);
    }

    public CombatVitals(int currentHp, int maxHp) {
        this(currentHp, maxHp, List.of());
    }

    public static CombatVitals of(CombatantState combatant) {
        return combatant == null ? null : new CombatVitals(
                combatant.currentHp(), combatant.maxHp(), combatant.statusIds());
    }

    private static List<String> copyStatuses(List<String> values) {
        if (values == null || values.isEmpty()) return List.of();
        List<String> out = new ArrayList<>();
        for (String value : values) {
            if (value != null && !value.isBlank()) out.add(value.trim());
        }
        return List.copyOf(out);
    }
}
