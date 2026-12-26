package com.wanxiang.engine.domain.rules;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 一次服务端检定的确定性结果；可写入 checkLog 并供叙事引用。 */
public record CheckResult(
        String actorId,
        String attribute,
        String reason,
        String formula,
        List<Integer> rolls,
        int modifier,
        int total,
        int dc,
        boolean success,
        int margin
) {
    public CheckResult {
        actorId = actorId == null ? "" : actorId.trim();
        attribute = attribute == null ? "" : attribute.trim();
        reason = reason == null ? "" : reason.trim();
        formula = formula == null ? "" : formula;
        rolls = rolls == null ? List.of() : List.copyOf(rolls);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("actorId", actorId);
        out.put("attribute", attribute);
        out.put("reason", reason);
        out.put("formula", formula);
        out.put("rolls", new ArrayList<>(rolls));
        out.put("modifier", modifier);
        out.put("total", total);
        out.put("dc", dc);
        out.put("success", success);
        out.put("margin", margin);
        return out;
    }

    public static CheckResult fromMap(Map<?, ?> map) {
        if (map == null) return null;
        return new CheckResult(
                asString(map.get("actorId")),
                asString(map.get("attribute")),
                asString(map.get("reason")),
                asString(map.get("formula")),
                asIntList(map.get("rolls")),
                asInt(map.get("modifier")),
                asInt(map.get("total")),
                asInt(map.get("dc")),
                asBoolean(map.get("success")),
                asInt(map.get("margin"))
        );
    }

    private static List<Integer> asIntList(Object raw) {
        if (!(raw instanceof Collection<?> c)) return List.of();
        List<Integer> out = new ArrayList<>();
        for (Object value : c) out.add(asInt(value));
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

    private static boolean asBoolean(Object value) {
        if (value instanceof Boolean b) return b;
        return value != null && Boolean.parseBoolean(String.valueOf(value));
    }
}
