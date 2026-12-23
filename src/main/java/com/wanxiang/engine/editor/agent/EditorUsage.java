package com.wanxiang.engine.editor.agent;

import com.wanxiang.engine.ai.LlmResult;

import java.util.LinkedHashMap;
import java.util.Map;

/** 编辑器 Agent 会话用量累计工具，从 AgentService 抽离的纯计算逻辑。 */
public final class EditorUsage {

    private EditorUsage() {}

    public static void addUsage(AgentSession s, LlmResult result, long elapsedMs) {
        addUsage(s, result == null ? 0 : result.promptTokens(), result == null ? 0 : result.completionTokens(), elapsedMs);
    }

    public static void addUsage(AgentSession s, int promptTokens, int completionTokens, long elapsedMs) {
        Map<String, Object> u = s.getUsage() == null ? new LinkedHashMap<>() : new LinkedHashMap<>(s.getUsage());
        long requests = longVal(u.get("requests")) + 1;
        long prompt = longVal(u.get("promptTokens")) + Math.max(0, promptTokens);
        long completion = longVal(u.get("completionTokens")) + Math.max(0, completionTokens);
        long total = longVal(u.get("totalTokens")) + Math.max(0, promptTokens) + Math.max(0, completionTokens);
        long elapsed = longVal(u.get("elapsedMs")) + Math.max(0, elapsedMs);
        u.put("requests", requests);
        u.put("promptTokens", prompt);
        u.put("completionTokens", completion);
        u.put("totalTokens", total);
        u.put("elapsedMs", elapsed);
        s.setUsage(u);
    }

    public static Map<String, Object> defaultUsage() {
        Map<String, Object> u = new LinkedHashMap<>();
        u.put("requests", 0);
        u.put("promptTokens", 0);
        u.put("completionTokens", 0);
        u.put("totalTokens", 0);
        u.put("elapsedMs", 0);
        return u;
    }

    private static long longVal(Object v) {
        if (v instanceof Number n) return n.longValue();
        if (v == null) return 0L;
        try { return Long.parseLong(String.valueOf(v).trim()); } catch (Exception e) { return 0L; }
    }
}
