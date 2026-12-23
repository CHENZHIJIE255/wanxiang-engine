package com.wanxiang.engine.ai;

import dev.langchain4j.agent.tool.ToolSpecification;

import java.util.List;
import java.util.function.Consumer;

/** 模型调用接口；实现可接 OpenAI 兼容端点或本地 Mock */
public interface LlmService {
    String chat(String systemPrompt, String userPrompt);

    default LlmResult chatDetailed(String systemPrompt, String userPrompt) {
        String content = chat(systemPrompt, userPrompt);
        return new LlmResult(content, 0, 0);
    }

    /** 带用途标记的调用：purpose 可为 "editor"（剧本创作/编辑）等；默认实现退化为普通 chatDetailed */
    default LlmResult chatDetailed(String systemPrompt, String userPrompt, String purpose) {
        return chatDetailed(systemPrompt, userPrompt);
    }

    /** 当前模型是否支持原生 tool calling（OpenAI 兼容 tools 参数） */
    default boolean supportsNativeTools() {
        return false;
    }

    /**
     * 原生工具调用：传入消息历史与工具 JSON Schema，返回文本/工具调用列表与 token 用量。
     * 不支持原生工具的模型实现保持默认抛异常，由调用方回退到 JSON 协议提示词。
     */
    default LlmToolChatResult chatWithTools(String systemPrompt, List<LlmMessage> messages,
                                            List<ToolSpecification> tools, String purpose) {
        throw new UnsupportedOperationException("Native tool calling is not supported by this model");
    }

    /**
     * 流式调用：onToken 接收增量文本片段；返回最终完整内容与 token 用量。
     * 默认实现退化为一次性调用后把完整内容作为单个片段推送。
     */
    default LlmResult chatStream(String systemPrompt, String userPrompt, String purpose, Consumer<String> onToken) {
        LlmResult r = chatDetailed(systemPrompt, userPrompt, purpose);
        if (onToken != null && r != null && r.content() != null && !r.content().isEmpty()) {
            onToken.accept(r.content());
        }
        return r;
    }
}
