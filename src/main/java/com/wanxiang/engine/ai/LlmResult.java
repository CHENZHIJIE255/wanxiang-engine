package com.wanxiang.engine.ai;

/** 一次模型调用的返回内容与 token 用量（端点未返回 usage 时为 0） */
public record LlmResult(String content, int promptTokens, int completionTokens) {
    public int totalTokens() {
        return promptTokens + completionTokens;
    }
}
