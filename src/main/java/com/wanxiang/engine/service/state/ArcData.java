package com.wanxiang.engine.service.state;

import com.wanxiang.engine.domain.arc.Arc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Arc.data 只读访问：收口结局规则表与威胁步骤表。 */
public final class ArcData {

    private final Arc arc;

    private ArcData(Arc arc) {
        if (arc == null) throw new IllegalArgumentException("Arc is required");
        this.arc = arc;
    }

    public static ArcData of(Arc arc) {
        return new ArcData(arc);
    }

    public List<Map<String, Object>> endings() {
        return mapList(raw().get("endings"));
    }

    public List<Map<String, Object>> threats() {
        return mapList(raw().get("threats"));
    }

    private Map<String, Object> raw() {
        Map<String, Object> data = arc.getData();
        return data == null ? Map.of() : data;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> mapList(Object raw) {
        if (!(raw instanceof List<?> list)) return List.of();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object o : list) if (o instanceof Map<?, ?> m) out.add((Map<String, Object>) m);
        return out;
    }
}
