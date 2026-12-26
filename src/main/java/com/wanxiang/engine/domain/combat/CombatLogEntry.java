package com.wanxiang.engine.domain.combat;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 战斗内不可变日志条目；随 CombatState 一起提交、保存和快照回滚。 */
public record CombatLogEntry(
        int roundNo,
        CombatLogKind kind,
        String actorId,
        String targetId,
        int amount,
        String detail,
        CombatVitals actorVitals,
        CombatVitals targetVitals
) {
    public CombatLogEntry(int roundNo, CombatLogKind kind, String actorId, String targetId,
                          int amount, String detail) {
        this(roundNo, kind, actorId, targetId, amount, detail, null, null);
    }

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
        if (actorVitals != null) out.put("actorVitals", vitalsToMap(actorVitals));
        if (targetVitals != null) out.put("targetVitals", vitalsToMap(targetVitals));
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
                asString(map.get("detail")),
                vitalsFromMap(map.get("actorVitals")),
                vitalsFromMap(map.get("targetVitals"))
        );
    }

    private static Map<String, Object> vitalsToMap(CombatVitals vitals) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("currentHp", vitals.currentHp());
        m.put("maxHp", vitals.maxHp());
        m.put("statusIds", new ArrayList<>(vitals.statusIds()));
        return m;
    }

    private static CombatVitals vitalsFromMap(Object raw) {
        if (!(raw instanceof Map<?, ?> m)) return null;
        List<String> statuses = new ArrayList<>();
        if (m.get("statusIds") instanceof Collection<?> c) {
            for (Object item : c) if (item != null) statuses.add(String.valueOf(item));
        }
        try {
            return new CombatVitals(asInt(m.get("currentHp")), asInt(m.get("maxHp")), statuses);
        } catch (IllegalArgumentException e) {
            return null;
        }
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
