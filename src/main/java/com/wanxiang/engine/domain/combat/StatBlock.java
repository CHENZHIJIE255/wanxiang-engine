package com.wanxiang.engine.domain.combat;

import java.util.LinkedHashMap;
import java.util.Map;

/** 战斗者属性快照：动态属性键映射为 typed int 值，不暴露任意 Object Map。 */
public record StatBlock(Map<String, Integer> values) {

    public StatBlock {
        values = values == null ? Map.of() : Map.copyOf(values);
    }

    public static StatBlock empty() {
        return new StatBlock(Map.of());
    }

    public boolean has(String name) {
        return name != null && values.containsKey(name);
    }

    public int require(String name) {
        Integer value = name == null ? null : values.get(name);
        if (value == null) throw new IllegalArgumentException("Unknown combat stat: " + name);
        return value;
    }

    public int getOrDefault(String name, int fallback) {
        Integer value = name == null ? null : values.get(name);
        return value == null ? fallback : value;
    }

    public Map<String, Integer> toMap() {
        return new LinkedHashMap<>(values);
    }

    public static StatBlock fromMap(Map<?, ?> map) {
        if (map == null || map.isEmpty()) return empty();
        Map<String, Integer> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : map.entrySet()) {
            if (e.getKey() == null || e.getValue() == null) continue;
            int value;
            if (e.getValue() instanceof Number n) {
                value = n.intValue();
            } else {
                try {
                    value = Integer.parseInt(String.valueOf(e.getValue()).trim());
                } catch (NumberFormatException ignored) {
                    continue;
                }
            }
            out.put(String.valueOf(e.getKey()), value);
        }
        return new StatBlock(out);
    }
}
