package com.wanxiang.engine.service;

import com.wanxiang.engine.entity.SaveState;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 存档 data map 的读写小工具，统一缺省值处理 */
public final class StateData {

    private StateData() {}

    @SuppressWarnings("unchecked")
    public static Map<String, Object> map(SaveState st, String key) {
        Object o = st.getData().get(key);
        if (o instanceof Map) return (Map<String, Object>) o;
        Map<String, Object> m = new LinkedHashMap<>();
        st.getData().put(key, m);
        return m;
    }

    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> inventory(SaveState st) {
        Object o = st.getData().get("inventory");
        if (o instanceof List) return (List<Map<String, Object>>) o;
        List<Map<String, Object>> l = new ArrayList<>();
        st.getData().put("inventory", l);
        return l;
    }

    @SuppressWarnings("unchecked")
    public static List<String> stringList(SaveState st, String key) {
        Object o = st.getData().get(key);
        if (o instanceof List) return (List<String>) o;
        List<String> l = new ArrayList<>();
        st.getData().put(key, l);
        return l;
    }

    public static int num(Object o, int def) {
        if (o instanceof Number n) return n.intValue();
        try { return Integer.parseInt(String.valueOf(o)); } catch (Exception e) { return def; }
    }

    public static int turnNo(SaveState st) {
        return ((Number) st.getData().getOrDefault("turnNo", 0)).intValue();
    }

    public static String trim(String s, int n) {
        if (s == null) return "";
        return s.length() > n ? s.substring(0, n) : s;
    }
}
