package com.wanxiang.engine.domain.actor;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 角色长期战斗状态快照：HP 跨战斗持续，战斗结束写回 ActorData。 */
public record ActorCombatProfile(int currentHp, int maxHp, List<String> statusIds) {

    public ActorCombatProfile {
        if (maxHp < 1) throw new IllegalArgumentException("maxHp must be positive");
        if (currentHp < 0) throw new IllegalArgumentException("currentHp cannot be negative");
        if (currentHp > maxHp) throw new IllegalArgumentException("currentHp cannot exceed maxHp");
        statusIds = copyStrings(statusIds);
    }

    public static ActorCombatProfile initial(int maxHp) {
        return new ActorCombatProfile(maxHp, maxHp, List.of());
    }

    public static ActorCombatProfile fromStats(Map<?, ?> stats) {
        int max = asInt(stats == null ? null : stats.get("maxHp"), -1);
        if (max < 1) max = asInt(stats == null ? null : stats.get("hp"), 100);
        if (max < 1) max = 100;
        int current = asInt(stats == null ? null : stats.get("currentHp"), max);
        current = Math.max(0, Math.min(max, current));
        return new ActorCombatProfile(current, max, List.of());
    }

    public Map<String, Object> toMap() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("currentHp", currentHp);
        out.put("maxHp", maxHp);
        out.put("statusIds", new ArrayList<>(statusIds));
        return out;
    }

    public static ActorCombatProfile fromMap(Map<?, ?> map) {
        if (map == null) throw new IllegalArgumentException("combatProfile map is required");
        int max = asInt(map.get("maxHp"), -1);
        if (max < 1) throw new IllegalArgumentException("maxHp is required");
        int current = asInt(map.get("currentHp"), max);
        return new ActorCombatProfile(current, max, asStringList(map.get("statusIds")));
    }

    private static List<String> copyStrings(List<String> values) {
        if (values == null || values.isEmpty()) return List.of();
        List<String> out = new ArrayList<>();
        for (String value : values) if (value != null && !value.isBlank()) out.add(value.trim());
        return List.copyOf(out);
    }

    private static List<String> asStringList(Object raw) {
        if (!(raw instanceof Collection<?> c)) return List.of();
        List<String> out = new ArrayList<>();
        for (Object value : c) if (value != null) out.add(String.valueOf(value));
        return List.copyOf(out);
    }

    private static int asInt(Object value, int fallback) {
        if (value instanceof Number n) return n.intValue();
        if (value == null) return fallback;
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
