package com.wanxiang.engine.ai;

import java.util.List;

/**
 * 原生工具调用协议的消息（与具体模型提供商解耦）。
 * role: system | user | assistant | tool
 * - assistant 可携带 toolCalls（content 可为思考文本）
 * - tool 必须携带 toolCallId 与 toolName
 */
public record LlmMessage(String role, String content, List<LlmToolCall> toolCalls,
                         String toolCallId, String toolName, Boolean isError) {

    public static LlmMessage system(String content) {
        return new LlmMessage("system", content == null ? "" : content, List.of(), null, null, null);
    }

    public static LlmMessage user(String content) {
        return new LlmMessage("user", content == null ? "" : content, List.of(), null, null, null);
    }

    public static LlmMessage assistant(String content, List<LlmToolCall> toolCalls) {
        return new LlmMessage("assistant", content == null ? "" : content,
                toolCalls == null ? List.of() : List.copyOf(toolCalls), null, null, null);
    }

    public static LlmMessage tool(String toolCallId, String toolName, String content, boolean isError) {
        return new LlmMessage("tool", content == null ? "" : content, List.of(),
                toolCallId, toolName, isError);
    }
}
