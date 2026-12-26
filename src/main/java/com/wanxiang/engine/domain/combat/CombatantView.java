package com.wanxiang.engine.domain.combat;

import java.util.ArrayList;
import java.util.List;

/** 公式求值使用的不可变战斗者快照；不暴露 CombatState 或持久化对象。 */
public record CombatantView(
        String actorId,
        String name,
        String side,
        int currentHp,
        int maxHp,
        StatBlock stats,
        List<String> statusIds,
        List<String> itemIds
) {
    public CombatantView {
        actorId = actorId == null ? "" : actorId.trim();
        name = name == null ? "" : name.trim();
        side = side == null ? "" : side.trim();
        stats = stats == null ? StatBlock.empty() : stats;
        statusIds = statusIds == null ? List.of() : List.copyOf(statusIds);
        itemIds = itemIds == null ? List.of() : List.copyOf(itemIds);
    }

    public static CombatantView from(CombatantState state) {
        if (state == null) return null;
        return new CombatantView(state.actorId(), state.name(), state.side(),
                state.currentHp(), state.maxHp(), state.stats(),
                new ArrayList<>(state.statusIds()), List.of());
    }
}
