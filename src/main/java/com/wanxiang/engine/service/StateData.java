package com.wanxiang.engine.service;

import com.wanxiang.engine.domain.state.SaveState;

/** 通用值解析小工具：map 行字段数值解析与文本截断；存档状态读写统一走 SaveStateData。 */
public final class StateData {

    private StateData() {}

    public static int num(Object o, int def) {
        if (o instanceof Number n) return n.intValue();
        try { return Integer.parseInt(String.valueOf(o)); } catch (Exception e) { return def; }
    }

    public static String trim(String s, int n) {
        if (s == null) return "";
        return s.length() > n ? s.substring(0, n) : s;
    }
}
