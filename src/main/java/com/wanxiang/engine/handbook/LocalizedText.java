package com.wanxiang.engine.handbook;

/** 双语文本值对象；避免在业务代码里散落字符串 locale key。 */
public record LocalizedText(String zhCn, String en) {

    public LocalizedText {
        zhCn = zhCn == null ? "" : zhCn;
        en = en == null ? "" : en;
    }

    public static LocalizedText empty() {
        return new LocalizedText("", "");
    }

    public boolean isEmpty() {
        return zhCn.isEmpty() && en.isEmpty();
    }

    public String get(String locale) {
        if (locale != null && locale.trim().toLowerCase().startsWith("en")) return en;
        return zhCn;
    }
}
