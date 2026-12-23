package com.wanxiang.engine.editor.prompt;
import com.wanxiang.engine.editor.agent.AgentService;
import com.wanxiang.engine.editor.agent.AgentSession;
import com.wanxiang.engine.editor.tools.EditorArgUtils;

import com.wanxiang.engine.ai.LlmMessage;
import com.wanxiang.engine.ai.TokenCounter;
import com.wanxiang.engine.ai.LlmToolCall;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** 编辑器 Agent 原生工具调用历史组装，从 AgentService 抽离。 */
public final class EditorNativeHistoryBuilder {

    private EditorNativeHistoryBuilder() {}

    public static List<LlmMessage> build(AgentSession session, int maxPromptTokens, int maxPromptChars, ObjectMapper om) {
        List<Map<String, Object>> msgs = session.getMessages() == null ? List.of() : session.getMessages();
        List<LlmMessage> all = new ArrayList<>();
        String pendingCallId = null;
        String pendingCallName = null;
        for (int i = 0; i < msgs.size(); i++) {
            Map<String, Object> m = msgs.get(i);
            if (m == null) continue;
            String role = String.valueOf(m.getOrDefault("role", ""));
            String kind = m.get("kind") == null ? "" : String.valueOf(m.get("kind"));
            String content = m.get("content") == null ? "" : String.valueOf(m.get("content"));
            if ("user".equals(role)) {
                StringBuilder ub = new StringBuilder(content);
                if (m.get("mentions") instanceof List<?> mentions && !mentions.isEmpty()) {
                    List<String> tags = new ArrayList<>();
                    for (Object mo : mentions) {
                        if (mo instanceof Map<?, ?> mm) {
                            Object tv = mm.get("type");
                            Object iv = mm.get("id");
                            String type = tv == null ? "" : String.valueOf(tv);
                            String mid = iv == null ? "" : String.valueOf(iv);
                            tags.add("@" + type + (mid.isBlank() ? "" : ":" + mid));
                        }
                    }
                    if (!tags.isEmpty()) ub.append("\n[mentions: ").append(String.join(", ", tags)).append("]");
                }
                all.add(LlmMessage.user(ub.toString()));
                pendingCallId = null;
                pendingCallName = null;
            } else if ("assistant".equals(role)) {
                if ("tool_call".equals(kind)) {
                    String id = m.get("toolCallId") == null ? "" : String.valueOf(m.get("toolCallId")).trim();
                    if (id.isBlank()) id = "call_hist_" + i;
                    String tool = m.get("tool") == null ? "" : String.valueOf(m.get("tool"));
                    String args = toJsonSafe(om, m.get("args"));
                    all.add(LlmMessage.assistant(content, List.of(new LlmToolCall(id, tool, args))));
                    pendingCallId = id;
                    pendingCallName = tool;
                } else if ("invalid".equals(kind) || "error".equals(kind)) {
                    // 无效输出/系统错误不进入原生消息历史
                } else {
                    all.add(LlmMessage.assistant(content, List.of()));
                    pendingCallId = null;
                    pendingCallName = null;
                }
            } else if ("tool".equals(role)) {
                String id = m.get("toolCallId") == null ? "" : String.valueOf(m.get("toolCallId")).trim();
                if (id.isBlank()) id = pendingCallId == null ? "" : pendingCallId;
                String tool = m.get("tool") == null ? "" : String.valueOf(m.get("tool"));
                if (tool.isBlank()) tool = pendingCallName == null ? "" : pendingCallName;
                if (id.isBlank()) continue;
                boolean isError = Boolean.FALSE.equals(m.get("ok"));
                all.add(LlmMessage.tool(id, tool, EditorArgUtils.truncate(content, 12000), isError));
                pendingCallId = null;
                pendingCallName = null;
            }
        }
        int charBudget = Math.max(8000, maxPromptChars);
        int tokenBudget = Math.max(2000, maxPromptTokens > 0 ? maxPromptTokens : 24000);
        int usedChars = 0;
        int usedTokens = 0;
        List<LlmMessage> picked = new ArrayList<>();
        for (int i = all.size() - 1; i >= 0; i--) {
            LlmMessage m = all.get(i);
            String block = historyBlockText(m);
            int blockTokens = TokenCounter.count(block);
            if (!picked.isEmpty() && (usedChars + block.length() > charBudget || usedTokens + blockTokens > tokenBudget)) break;
            picked.add(m);
            usedChars += block.length();
            usedTokens += blockTokens;
        }
        Collections.reverse(picked);
        // 清理被预算截断后留下的孤立 tool 结果或缺少结果的 assistant tool_call
        boolean changed = true;
        while (changed) {
            changed = false;
            java.util.Set<String> callIds = new java.util.HashSet<>();
            for (LlmMessage m : picked) {
                if ("assistant".equals(m.role())) {
                    for (LlmToolCall c : m.toolCalls()) callIds.add(c.id());
                }
            }
            java.util.Set<String> resultIds = new java.util.HashSet<>();
            for (LlmMessage m : picked) {
                if ("tool".equals(m.role()) && m.toolCallId() != null) resultIds.add(m.toolCallId());
            }
            List<LlmMessage> cleaned = new ArrayList<>();
            for (LlmMessage m : picked) {
                if ("tool".equals(m.role()) && (m.toolCallId() == null || !callIds.contains(m.toolCallId()))) {
                    changed = true;
                    continue;
                }
                if ("assistant".equals(m.role()) && !m.toolCalls().isEmpty()) {
                    List<LlmToolCall> kept = new ArrayList<>();
                    for (LlmToolCall c : m.toolCalls()) {
                        if (resultIds.contains(c.id())) kept.add(c);
                    }
                    if (kept.isEmpty()) {
                        changed = true;
                        continue;
                    }
                    if (kept.size() != m.toolCalls().size()) {
                        cleaned.add(LlmMessage.assistant(m.content(), kept));
                        changed = true;
                        continue;
                    }
                }
                cleaned.add(m);
            }
            picked = cleaned;
        }
        return picked;
    }

    private static String toJsonSafe(ObjectMapper om, Object value) {
        try { return om.writeValueAsString(value == null ? Map.of() : value); }
        catch (Exception e) { return "{}"; }
    }

    private static String historyBlockText(LlmMessage m) {
        StringBuilder sb = new StringBuilder();
        sb.append(m.content() == null ? "" : m.content());
        if (m.toolCalls() != null) {
            for (LlmToolCall c : m.toolCalls()) {
                sb.append("\n").append(c.id()).append(" ").append(c.name()).append(" ").append(c.argumentsJson());
            }
        }
        return sb.toString();
    }


}
