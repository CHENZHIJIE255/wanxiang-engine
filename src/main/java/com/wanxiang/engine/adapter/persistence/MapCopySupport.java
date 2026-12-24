package com.wanxiang.engine.adapter.persistence;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 持久化映射共用的深拷贝工具，避免领域对象与实体共享可变集合。 */
final class MapCopySupport {

    private MapCopySupport() {}

    static Map<String, Object> copyMap(Map<?, ?> source) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (source == null) return out;
        for (Map.Entry<?, ?> e : source.entrySet()) out.put(String.valueOf(e.getKey()), copyValue(e.getValue()));
        return out;
    }

    private static Object copyValue(Object value) {
        if (value instanceof Map<?, ?> m) return copyMap(m);
        if (value instanceof List<?> l) {
            List<Object> out = new ArrayList<>(l.size());
            for (Object o : l) out.add(copyValue(o));
            return out;
        }
        return value;
    }
}
