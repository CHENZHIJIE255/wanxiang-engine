package com.wanxiang.engine.editor.protocol;
import com.wanxiang.engine.editor.tools.EditorArgUtils;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.ai.LlmToolCall;
import com.wanxiang.engine.ai.LlmResult;
import com.wanxiang.engine.ai.LlmToolChatResult;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 编辑器 Agent 模型结果到内部动作/工具消息的适配，从 AgentService 抽离。 */
public final class EditorResultAdapter {

    private EditorResultAdapter() {}

    private static String toJsonSafe(ObjectMapper om, Object value) {
        try { return om.writeValueAsString(value == null ? Map.of() : value); }
        catch (Exception e) { return "{}"; }
    }

    public static ModelTurn fromJsonResult(ObjectMapper om, LlmResult result) {
        String content = result == null || result.content() == null ? "" : result.content();
        ParsedAction action = EditorProtocolParser.parseAction(om, content);
        return new ModelTurn(content, List.of(action),
                result == null ? 0 : result.promptTokens(),
                result == null ? 0 : result.completionTokens(), content);
    }

    public static ModelTurn fromNativeResult(ObjectMapper om, LlmToolChatResult result) {
        if (result == null) {
            return new ModelTurn("", List.of(new ParsedAction(ActionKind.INVALID, null, Map.of(), null, null, "Model returned empty response")), 0, 0, "");
        }
        String text = result.content() == null ? "" : result.content().trim();
        if (!result.hasToolCalls()) {
            return new ModelTurn(text, List.of(EditorProtocolParser.nativeFinalAction(om, text)),
                    result.promptTokens(), result.completionTokens(), text);
        }
        List<ParsedAction> actions = new ArrayList<>();
        StringBuilder raw = new StringBuilder();
        String thought = text;
        for (LlmToolCall call : result.toolCalls()) {
            if (call == null) continue;
            String name = call.name() == null ? "" : call.name().trim();
            String argsRaw = call.argumentsJson() == null ? "" : call.argumentsJson().trim();
            if (!raw.isEmpty()) raw.append("\n");
            raw.append(call.id()).append(" ").append(name).append(" ").append(argsRaw);
            Map<String, Object> args = new LinkedHashMap<>();
            String argError = null;
            if (!argsRaw.isEmpty()) {
                try {
                    JsonNode node = om.readTree(argsRaw);
                    if (node == null || !node.isObject()) {
                        argError = "Arguments for tool \"" + name + "\" must be a JSON object";
                    } else {
                        args = om.convertValue(node, new TypeReference<LinkedHashMap<String, Object>>() {});
                    }
                } catch (Exception e) {
                    argError = "Invalid JSON arguments for tool \"" + name + "\": "
                            + EditorArgUtils.truncate(e.getMessage() == null ? "parse error" : e.getMessage(), 180);
                }
            }
            String callId = call.id() == null || call.id().isBlank()
                    ? "call_local_" + UUID.randomUUID().toString().substring(0, 8) : call.id();
            actions.add(new ParsedAction(ActionKind.TOOL, name, args, null, thought, argError, callId));
            thought = "";
        }
        if (actions.isEmpty()) {
            return new ModelTurn(text, List.of(new ParsedAction(ActionKind.INVALID, null, Map.of(), null, null, "Model returned empty tool call")),
                    result.promptTokens(), result.completionTokens(), raw.toString());
        }
        return new ModelTurn(text, actions, result.promptTokens(), result.completionTokens(), raw.toString());
    }

    public static void attachToolCallId(Map<String, Object> msg, String callId) {
        if (callId != null && !callId.isBlank()) msg.put("toolCallId", callId);
    }

    public static String outcomeContent(ObjectMapper om, ToolOutcome o) {
        if (o == null) return "";
        if (o.ok) return o.result == null ? "" : o.result;
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("ok", false);
        Map<String, Object> err = new LinkedHashMap<>();
        err.put("code", o.errorCode == null || o.errorCode.isBlank() ? "TOOL_ERROR" : o.errorCode);
        err.put("message", o.result == null ? "Tool failed" : o.result);
        if (o.errorHint != null && !o.errorHint.isBlank()) err.put("hint", o.errorHint);
        root.put("error", err);
        return toJsonSafe(om, root);
    }

    // ================= 解析 / 会话内部工具 =================



}
