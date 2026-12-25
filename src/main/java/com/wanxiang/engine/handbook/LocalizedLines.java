package com.wanxiang.engine.handbook;

import java.util.List;

/** 双语列表值对象（limits / consequences）。 */
public record LocalizedLines(List<String> zhCn, List<String> en) {

    public LocalizedLines {
        zhCn = zhCn == null ? List.of() : List.copyOf(zhCn);
        en = en == null ? List.of() : List.copyOf(en);
    }

    public static LocalizedLines empty() {
        return new LocalizedLines(List.of(), List.of());
    }

    public boolean isEmpty() {
        return zhCn.isEmpty() && en.isEmpty();
    }

    public List<String> get(String locale) {
        if (locale != null && locale.trim().toLowerCase().startsWith("en")) return en;
        return zhCn;
    }
}
