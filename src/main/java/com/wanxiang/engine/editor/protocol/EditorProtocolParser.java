package com.wanxiang.engine.editor.protocol;
import com.wanxiang.engine.editor.agent.AgentService;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** 编辑器 Agent 动作 JSON 协议解析，从 AgentService 抽离的纯解析逻辑。 */
public final class EditorProtocolParser {

    private EditorProtocolParser() {}

    public static ParsedAction parseAction(ObjectMapper om, String raw) {
        String text = raw == null ? "" : raw.trim();
        if (text.isEmpty()) return new ParsedAction(ActionKind.INVALID, null, Map.of(), null, null, "Model returned empty content");
        if (text.startsWith("```")) {
            int nl = text.indexOf('\n');
            if (nl > 0) text = text.substring(nl + 1).trim();
            if (text.endsWith("```")) text = text.substring(0, text.length() - 3).trim();
        }
        int first = text.indexOf('{');
        int last = text.lastIndexOf('}');
        if (first < 0) return finalAction(text);
        if (last <= first) return new ParsedAction(ActionKind.INVALID, null, Map.of(), null, null, "Incomplete JSON object (possibly truncated)");
        String json = text.substring(first, last + 1);
        JsonNode node;
        try {
            // 拒绝一个回复里拼接多个 JSON 对象（模型有时会重复输出多个 tool call 或伪造 TOOL_RESULT）
            node = om.reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readTree(json);
        } catch (Exception e) {
            String msg = e.getMessage() == null ? "" : e.getMessage();
            if (msg.contains("Trailing token") || msg.contains("Unexpected token") && json.indexOf('{', 1) > 0) {
                return new ParsedAction(ActionKind.INVALID, null, Map.of(), null, null,
                        "Multiple JSON objects or trailing content found; output exactly one JSON object per turn");
            }
            return new ParsedAction(ActionKind.INVALID, null, Map.of(), null, null, "Invalid JSON: " + truncate(msg, 200));
        }
        if (node == null || !node.isObject()) return new ParsedAction(ActionKind.INVALID, null, Map.of(), null, null, "Response must be a JSON object");
        String type = node.path("type").asText("").trim().toLowerCase(Locale.ROOT);
        String thought = node.path("thought").asText(node.path("reason").asText(""));
        if (type.isEmpty() && (node.has("tool") || node.has("tool_name") || node.has("toolName"))) type = "tool";
        if (type.isEmpty() && node.has("message")) type = "final";
        if (type.equals("final") || type.equals("text") || type.equals("answer")) {
            String message = node.path("message").asText("");
            if (message.isBlank()) message = node.path("content").asText(node.path("text").asText(node.path("final").asText("")));
            return finalAction(message);
        }
        if (type.equals("tool") || type.equals("tool_call") || type.equals("call")) {
            String tool = node.path("tool").asText("");
            if (tool.isBlank()) tool = node.path("tool_name").asText("");
            if (tool.isBlank()) tool = node.path("toolName").asText("");
            if (tool.isBlank()) tool = node.path("name").asText("");
            if (tool.isBlank()) tool = node.path("action").asText("");
            if (tool.isBlank() && node.path("function").isObject()) tool = node.path("function").path("name").asText("");
            tool = tool.trim();
            if (tool.isEmpty()) {
                return new ParsedAction(ActionKind.INVALID, null, Map.of(), null, null,
                        "Tool call is missing tool name (use key \"tool\" with a tool name such as read_file)");
            }
            JsonNode argsNode = node.path("args");
            if (argsNode.isMissingNode() || argsNode.isNull()) argsNode = node.path("arguments");
            if (argsNode.isMissingNode() || argsNode.isNull()) argsNode = node.path("input");
            Map<String, Object> args = new LinkedHashMap<>();
            if (argsNode.isTextual()) {
                try {
                    JsonNode parsed = om.readTree(argsNode.asText());
                    if (!parsed.isObject()) return new ParsedAction(ActionKind.INVALID, null, Map.of(), null, null, "tool args must be a JSON object");
                    args = om.convertValue(parsed, new TypeReference<LinkedHashMap<String, Object>>() {});
                } catch (Exception e) {
                    return new ParsedAction(ActionKind.INVALID, null, Map.of(), null, null, "tool args string is not valid JSON");
                }
            } else if (argsNode.isObject()) {
                args = om.convertValue(argsNode, new TypeReference<LinkedHashMap<String, Object>>() {});
            } else if (!argsNode.isMissingNode() && !argsNode.isNull()) {
                return new ParsedAction(ActionKind.INVALID, null, Map.of(), null, null, "tool args must be a JSON object");
            }
            return new ParsedAction(ActionKind.TOOL, tool, args, null, thought, null);
        }
        return new ParsedAction(ActionKind.INVALID, null, Map.of(), null, null, "Unknown response type: " + type);
    }

    public static ParsedAction finalAction(String message) {
        return new ParsedAction(ActionKind.FINAL, null, Map.of(), message, "", null);
    }

    /** 给本轮结束消息附加修订范围，前端可据此展示“本轮改动”累计 diff */

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }

    public static ParsedAction nativeFinalAction(ObjectMapper om, String text) {
        String t = text == null ? "" : text.trim();
        if (t.isEmpty()) {
            return new ParsedAction(ActionKind.INVALID, null, Map.of(), null, null, "Model returned empty response");
        }
        if (t.startsWith("{") && t.endsWith("}")) {
            try {
                JsonNode n = om.readTree(t);
                String type = n.path("type").asText("").trim().toLowerCase(Locale.ROOT);
                if (type.equals("final") || type.equals("text") || type.equals("answer")) {
                    String msg = n.path("message").asText("");
                    if (msg.isBlank()) msg = n.path("content").asText(n.path("text").asText(""));
                    if (!msg.isBlank()) return finalAction(msg);
                }
            } catch (Exception ignored) {
                // 非 JSON 行，按普通文本处理
            }
        }
        return finalAction(t);
    }
}
