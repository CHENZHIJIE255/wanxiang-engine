package com.wanxiang.engine.ai;

/** 模型通过原生 tool calling 发出的单个工具调用请求 */
public record LlmToolCall(String id, String name, String argumentsJson) {
}
