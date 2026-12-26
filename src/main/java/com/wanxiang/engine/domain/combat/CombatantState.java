package com.wanxiang.engine.domain.combat;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 战斗参与者的持久化状态；HP 为跨战斗持续资源，HP 0 不自动等于死亡。 */
public record CombatantState(
        String actorId,
        String name,
        String side,
        int currentHp,
        int maxHp,
        List<String> statusIds,
        StatBlock stats
) {
    public CombatantState(String actorId, String name, String side, int currentHp, int maxHp, List<String> statusIds) {
        this(actorId, name, side, currentHp, maxHp, statusIds, StatBlock.empty());
    }

    public CombatantState {
        actorId = actorId == null ? "" : actorId.trim();
        if (actorId.isBlank()) throw new IllegalArgumentException("actorId is required");
        name = name == null ? "" : name.trim();
        side = side == null ? "" : side.trim();
        if (side.isBlank()) throw new IllegalArgumentException("side is required");
        if (maxHp < 1) throw new IllegalArgumentException("maxHp must be positive");
        if (currentHp < 0) throw new IllegalArgumentException("currentHp cannot be negative");
        if (currentHp > maxHp) throw new IllegalArgumentException("currentHp cannot exceed maxHp");
        statusIds = copyStrings(statusIds);
        stats = stats == null ? StatBlock.empty() : stats;
    }

    public CombatantState withCurrentHp(int hp) {
        return new CombatantState(actorId, name, side, hp, maxHp, statusIds, stats);
    }

    public CombatantState addStatus(String statusId) {
        if (statusId == null || statusId.isBlank() || statusIds.contains(statusId.trim())) return this;
        List<String> next = new ArrayList<>(statusIds);
        next.add(statusId.trim());
        return new CombatantState(actorId, name, side, currentHp, maxHp, next, stats);
    }

    public CombatantState removeStatus(String statusId) {
        if (statusId == null || statusId.isBlank() || !statusIds.contains(statusId.trim())) return this;
        List<String> next = new ArrayList<>(statusIds);
        next.remove(statusId.trim());
        return new CombatantState(actorId, name, side, currentHp, maxHp, next, stats);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("actorId", actorId);
        out.put("name", name);
        out.put("side", side);
        out.put("currentHp", currentHp);
        out.put("maxHp", maxHp);
        out.put("statusIds", new ArrayList<>(statusIds));
        out.put("stats", stats.toMap());
        return out;
    }

    public static CombatantState fromMap(Map<?, ?> map) {
        if (map == null) return null;
        StatBlock stats = map.get("stats") instanceof Map<?, ?> m ? StatBlock.fromMap(m) : StatBlock.empty();
        return new CombatantState(
                asString(map.get("actorId")),
                asString(map.get("name")),
                asString(map.get("side")),
                asInt(map.get("currentHp")),
                asInt(map.get("maxHp")),
                asStringList(map.get("statusIds")),
                stats
        );
    }

    private static List<String> copyStrings(List<String> values) {
        if (values == null || values.isEmpty()) return List.of();
        List<String> out = new ArrayList<>();
        for (String value : values) if (value != null && !value.isBlank()) out.add(value);
        return List.copyOf(out);
    }

    private static List<String> asStringList(Object raw) {
        if (!(raw instanceof Collection<?> c)) return List.of();
        List<String> out = new ArrayList<>();
        for (Object value : c) if (value != null) out.add(String.valueOf(value));
        return List.copyOf(out);
    }

    private static String asString(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static int asInt(Object value) {
        if (value instanceof Number n) return n.intValue();
        if (value == null) return 0;
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
