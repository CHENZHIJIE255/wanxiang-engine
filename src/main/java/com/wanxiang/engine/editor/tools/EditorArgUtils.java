package com.wanxiang.engine.editor.tools;
import com.wanxiang.engine.editor.agent.AgentService;

import java.util.Map;

/** 编辑器工具参数与文本截断辅助，从 AgentService 抽离的纯函数。 */
public final class EditorArgUtils {

    private EditorArgUtils() {}

    public static String arg(Map<String, Object> args, String... keys) {
        if (args == null) return "";
        for (String k : keys) {
            Object v = args.get(k);
            if (v != null) return String.valueOf(v);
        }
        return "";
    }

    public static boolean boolArg(Map<String, Object> args, String... keys) {
        if (args == null) return false;
        for (String k : keys) {
            Object v = args.get(k);
            if (v instanceof Boolean b) return b;
            if (v != null && ("true".equalsIgnoreCase(String.valueOf(v)) || "1".equals(String.valueOf(v)))) return true;
        }
        return false;
    }

    public static int intArg(Map<String, Object> args, String key, String alt, int def) {
        if (args == null) return def;
        Object v = args.containsKey(key) ? args.get(key) : args.get(alt);
        if (v instanceof Number n) return n.intValue();
        if (v != null) {
            try { return Integer.parseInt(String.valueOf(v).trim()); } catch (Exception ignored) { /* 非法数字使用默认值 */ }
        }
        return def;
    }

    public static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "\n… (truncated)";
    }
}
