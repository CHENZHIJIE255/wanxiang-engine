package com.wanxiang.engine.service.prompt;

import java.util.Map;

/**
 * 引擎上下文标签 / 机制通知文案配置（classpath:prompts/labels.xml）。
 * 文本由 XML 的 <text id="..."><![CDATA[...]]></text> 提供，Java 只保留排版逻辑；
 * 统一通过 PromptXmlConfigs（Jackson XML）加载，不在运行时自动翻译。
 */
public final class PromptLabels {

    private PromptLabels() {}

    public static String get(String id) {
        Map<String, String> map = PromptXmlConfigs.labels();
        String v = map.get(id);
        return v == null ? id : v;
    }

    /** 支持 {0}/{1} 占位符的简单格式化 */
    public static String format(String id, Object... args) {
        String pattern = get(id);
        if (args == null || args.length == 0) return pattern;
        String out = pattern;
        for (int i = 0; i < args.length; i++) {
            out = out.replace("{" + i + "}", args[i] == null ? "" : String.valueOf(args[i]));
        }
        return out;
    }

    public static int size() {
        return PromptXmlConfigs.labels().size();
    }
}
