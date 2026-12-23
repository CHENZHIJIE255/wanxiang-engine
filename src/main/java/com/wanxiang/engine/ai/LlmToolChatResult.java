package com.wanxiang.engine.ai;

import java.util.List;

/** 原生工具调用的一次模型返回：文本内容、工具调用列表与 token 用量 */
public record LlmToolChatResult(String content, List<LlmToolCall> toolCalls,
                                int promptTokens, int completionTokens) {

    public LlmToolChatResult {
        toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
        content = content == null ? "" : content;
    }

    public int totalTokens() {
        return promptTokens + completionTokens;
    }

    public boolean hasToolCalls() {
        return !toolCalls.isEmpty();
    }
}
