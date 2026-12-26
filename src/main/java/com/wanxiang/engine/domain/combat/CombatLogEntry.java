package com.wanxiang.engine.domain.combat;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** 战斗内不可变日志条目；随 CombatState 一起提交、保存和快照回滚。 */
public record CombatLogEntry(
        int roundNo,
        CombatLogKind kind,
        String actorId,
        String targetId,
        int amount,
        String detail
) {
    public CombatLogEntry {
        if (roundNo < 0) throw new IllegalArgumentException("roundNo cannot be negative");
        if (kind == null) throw new IllegalArgumentException("Combat log kind is required");
        actorId = actorId == null ? "" : actorId.trim();
        targetId = targetId == null ? "" : targetId.trim();
        detail = detail == null ? "" : detail.trim();
    }

    public Map<String, Object> toMap() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("roundNo", roundNo);
        out.put("kind", kind.name());
        out.put("actorId", actorId);
        out.put("targetId", targetId);
        out.put("amount", amount);
        out.put("detail", detail);
        return out;
    }

    public static CombatLogEntry fromMap(Map<?, ?> map) {
        if (map == null) return null;
        return new CombatLogEntry(
                asInt(map.get("roundNo")),
                asKind(map.get("kind")),
                asString(map.get("actorId")),
                asString(map.get("targetId")),
                asInt(map.get("amount")),
                asString(map.get("detail"))
        );
    }

    private static CombatLogKind asKind(Object value) {
        if (value == null) return CombatLogKind.TURN_ADVANCE;
        try {
            return CombatLogKind.valueOf(String.valueOf(value).trim().toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            return CombatLogKind.TURN_ADVANCE;
        }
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
