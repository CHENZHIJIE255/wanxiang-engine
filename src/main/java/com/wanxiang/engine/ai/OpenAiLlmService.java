package com.wanxiang.engine.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.support.LogRedactor;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import dev.langchain4j.model.output.FinishReason;
import dev.langchain4j.model.output.TokenUsage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * 真实模型调用：基于 LangChain4j 的 OpenAI 兼容接口（/v1/chat/completions）。
 * 开启方式：wanxiang.llm.mock=false，并配好 base-url / api-key / model。
 * 本地 Ollama / LM Studio 等无需 API Key 的端点可使用占位 Key；真正的本地性校验由 LlmRuntimeConfig 负责。
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "wanxiang.llm.mock", havingValue = "false")
public class OpenAiLlmService implements LlmService {

    private static final String LOCAL_PLACEHOLDER_KEY = "local-no-key";

    private final ObjectMapper om;
    private final String baseUrl;
    private final String apiKey;
    private final String model;
    private final Duration timeout;
    private final boolean jsonMode;
    private final String effort;
    private final double temperature;
    private final int maxTokens;

    /** 游戏回合与编辑器生成任务共用模型端点时的并发上限（含角色 Agent 并行调用） */
    @Value("${wanxiang.llm.max-concurrent:4}")
    private int maxConcurrent = 4;
    private volatile Semaphore concurrencyLimiter;

    /** 引导页/API 设置保存后的运行时配置；为 null 时使用构造参数（单测直接构造 / Holder 内部实例） */
    @Autowired(required = false)
    private LlmRuntimeConfig runtimeConfig;

    public OpenAiLlmService(
            ObjectMapper om,
            @Value("${wanxiang.llm.base-url:https://api.openai.com/v1}") String baseUrl,
            @Value("${wanxiang.llm.api-key:}") String apiKey,
            @Value("${wanxiang.llm.model:gpt-4o-mini}") String model,
            @Value("${wanxiang.llm.timeout-seconds:60}") int timeoutSeconds,
            @Value("${wanxiang.llm.json-mode:true}") boolean jsonMode,
            @Value("${wanxiang.llm.effort:high}") String effort,
            @Value("${wanxiang.llm.temperature:0.7}") double temperature,
            @Value("${wanxiang.llm.max-tokens:900}") int maxTokens) {
        this.om = om;
        String b = baseUrl == null ? "" : baseUrl.trim();
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        this.baseUrl = b;
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model;
        this.timeout = Duration.ofSeconds(Math.max(5, timeoutSeconds));
        this.jsonMode = jsonMode;
        this.effort = effort == null ? "" : effort.trim();
        this.temperature = temperature;
        this.maxTokens = maxTokens;
    }

    @Override
    public boolean supportsNativeTools() {
        return runtimeConfig == null || runtimeConfig.useRealModel();
    }

    @Override
    public String chat(String systemPrompt, String userPrompt) {
        return chatDetailed(systemPrompt, userPrompt).content();
    }

    @Override
    public LlmResult chatDetailed(String systemPrompt, String userPrompt) {
        return chatDetailed(systemPrompt, userPrompt, null);
    }

    @Override
    public LlmResult chatDetailed(String systemPrompt, String userPrompt, String purpose) {
        if (runtimeConfig != null) {
            return runtimeConfig.chatDetailed(systemPrompt, userPrompt, purpose);
        }
        Exception last = null;
        int attemptMaxTokens = maxTokens;
        int promptTokens = 0;
        int completionTokens = 0;
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                ChatModel chatModel = buildChatModel(attemptMaxTokens);
                ChatResponse response = chatModel.chat(buildMessages(systemPrompt, userPrompt));
                TokenUsage usage = response == null ? null : response.tokenUsage();
                if (usage != null) {
                    promptTokens += intVal(usage.inputTokenCount());
                    completionTokens += intVal(usage.outputTokenCount());
                }
                AiMessage ai = response == null ? null : response.aiMessage();
                String content = ai == null ? null : ai.text();
                FinishReason finishReason = response == null ? null : response.finishReason();
                if (content == null || content.isBlank()) {
                    throw new IllegalStateException("Model returned empty content (finish_reason=" + finishReason
                            + ", max_tokens=" + attemptMaxTokens + ")");
                }
                if (finishReason == FinishReason.LENGTH) {
                    // 思考 token 吃满 max_tokens 时 content 会被截断/为空；提高上限后重试一次
                    attemptMaxTokens = Math.min(16384, Math.max(attemptMaxTokens * 2, 8192));
                    throw new IllegalStateException("Model output was truncated (finish_reason=length, max_tokens=" + attemptMaxTokens + ")");
                }
                return new LlmResult(cleanContent(content), promptTokens, completionTokens);
            } catch (Exception e) {
                last = e;
                log.warn("模型调用失败（第 {} 次）：{}", attempt, safeMessage(e));
            }
        }
        throw new IllegalStateException("Model call failed: " + (last == null ? "unknown error" : safeMessage(last)), last);
    }

    @Override
    public LlmToolChatResult chatWithTools(String systemPrompt, List<LlmMessage> history,
                                           List<ToolSpecification> tools, String purpose) {
        if (runtimeConfig != null) {
            return runtimeConfig.chatWithTools(systemPrompt, history, tools, purpose);
        }
        Exception last = null;
        int attemptMaxTokens = maxTokens;
        int promptTokens = 0;
        int completionTokens = 0;
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                ChatModel chatModel = buildToolChatModel(attemptMaxTokens);
                ChatRequest request = ChatRequest.builder()
                        .messages(buildToolMessages(systemPrompt, history))
                        .toolSpecifications(tools == null ? List.of() : tools)
                        .build();
                ChatResponse response = chatModel.chat(request);
                TokenUsage usage = response == null ? null : response.tokenUsage();
                if (usage != null) {
                    promptTokens += intVal(usage.inputTokenCount());
                    completionTokens += intVal(usage.outputTokenCount());
                }
                AiMessage ai = response == null ? null : response.aiMessage();
                String content = ai == null || ai.text() == null ? "" : ai.text().trim();
                List<LlmToolCall> calls = new ArrayList<>();
                if (ai != null && ai.toolExecutionRequests() != null) {
                    for (ToolExecutionRequest req : ai.toolExecutionRequests()) {
                        if (req == null) continue;
                        calls.add(new LlmToolCall(req.id() == null ? "" : req.id(),
                                req.name() == null ? "" : req.name(),
                                req.arguments() == null ? "{}" : req.arguments()));
                    }
                }
                FinishReason finishReason = response == null ? null : response.finishReason();
                if (calls.isEmpty() && content.isBlank()) {
                    throw new IllegalStateException("Model returned empty content (finish_reason=" + finishReason
                            + ", max_tokens=" + attemptMaxTokens + ")");
                }
                if (finishReason == FinishReason.LENGTH) {
                    attemptMaxTokens = Math.min(16384, Math.max(attemptMaxTokens * 2, 8192));
                    throw new IllegalStateException("Model output was truncated (finish_reason=length, max_tokens=" + attemptMaxTokens + ")");
                }
                return new LlmToolChatResult(content, calls, promptTokens, completionTokens);
            } catch (Exception e) {
                last = e;
                log.warn("模型工具调用失败（第 {} 次）：{}", attempt, safeMessage(e));
            }
        }
        throw new IllegalStateException("Model tool call failed: " + (last == null ? "unknown error" : safeMessage(last)), last);
    }

    private List<ChatMessage> buildToolMessages(String systemPrompt, List<LlmMessage> history) {
        List<ChatMessage> messages = new ArrayList<>();
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            messages.add(SystemMessage.from(systemPrompt));
        }
        if (history != null) {
            for (LlmMessage m : history) {
                if (m == null) continue;
                String role = m.role() == null ? "" : m.role().trim().toLowerCase(java.util.Locale.ROOT);
                switch (role) {
                    case "system" -> messages.add(SystemMessage.from(m.content() == null ? "" : m.content()));
                    case "assistant" -> {
                        if (m.toolCalls() != null && !m.toolCalls().isEmpty()) {
                            List<ToolExecutionRequest> reqs = new ArrayList<>();
                            int idx = 0;
                            for (LlmToolCall call : m.toolCalls()) {
                                if (call == null) continue;
                                String id = call.id() == null || call.id().isBlank()
                                        ? "call_hist_" + (idx++) : call.id();
                                reqs.add(ToolExecutionRequest.builder()
                                        .id(id)
                                        .name(call.name() == null ? "" : call.name())
                                        .arguments(call.argumentsJson() == null || call.argumentsJson().isBlank()
                                                ? "{}" : call.argumentsJson())
                                        .build());
                            }
                            messages.add(reqs.isEmpty()
                                    ? AiMessage.from(m.content() == null ? "" : m.content())
                                    : AiMessage.from(m.content() == null ? "" : m.content(), reqs));
                        } else {
                            messages.add(AiMessage.from(m.content() == null ? "" : m.content()));
                        }
                    }
                    case "tool" -> {
                        String id = m.toolCallId() == null || m.toolCallId().isBlank()
                                ? "call_missing" : m.toolCallId();
                        ToolExecutionResultMessage.Builder tb = ToolExecutionResultMessage.builder()
                                .id(id)
                                .toolName(m.toolName() == null ? "" : m.toolName())
                                .text(m.content() == null ? "" : m.content());
                        if (m.isError() != null) tb.isError(m.isError());
                        messages.add(tb.build());
                    }
                    default -> messages.add(UserMessage.from(m.content() == null ? "" : m.content()));
                }
            }
        }
        return messages;
    }

    private ChatModel buildToolChatModel(int maxTokensForCall) {
        OpenAiChatModel.OpenAiChatModelBuilder b = OpenAiChatModel.builder()
                .baseUrl(baseUrl)
                .apiKey(apiKeyOrPlaceholder())
                .modelName(model)
                .temperature(temperature)
                .maxTokens(maxTokensForCall)
                .timeout(timeout)
                .maxRetries(0)
                .logRequests(false)
                .logResponses(false);
        // 原生工具调用不使用 response_format=json_object（两步协议互斥）
        if (!effort.isBlank()) b.reasoningEffort(effort);
        return b.build();
    }

    @Override
    public LlmResult chatStream(String systemPrompt, String userPrompt, String purpose, Consumer<String> onToken) {
        if (runtimeConfig != null) {
            return runtimeConfig.chatStream(systemPrompt, userPrompt, purpose, onToken);
        }
        Semaphore limiter = limiter();
        boolean acquired;
        try {
            acquired = limiter.tryAcquire(Math.max(1, timeout.toMillis()), TimeUnit.MILLISECONDS);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for an LLM concurrency slot", ie);
        }
        if (!acquired) {
            throw new IllegalStateException("Timed out waiting for an LLM concurrency slot (max-concurrent="
                    + Math.max(1, maxConcurrent) + ")");
        }
        try {
            StreamingChatModel streamingModel = buildStreamingModel();
            StringBuilder full = new StringBuilder();
            AtomicReference<ChatResponse> completed = new AtomicReference<>();
            AtomicReference<Throwable> failure = new AtomicReference<>();
            CountDownLatch latch = new CountDownLatch(1);
            streamingModel.chat(buildMessages(systemPrompt, userPrompt), new StreamingChatResponseHandler() {
                @Override
                public void onPartialResponse(String partialResponse) {
                    if (partialResponse == null || partialResponse.isEmpty()) return;
                    full.append(partialResponse);
                    if (onToken != null) {
                        try {
                            onToken.accept(partialResponse);
                        } catch (Exception ignored) {
                            // 前端断开/回调异常不能中断模型流
                        }
                    }
                }

                @Override
                public void onCompleteResponse(ChatResponse completeResponse) {
                    completed.set(completeResponse);
                    latch.countDown();
                }

                @Override
                public void onError(Throwable error) {
                    failure.set(error);
                    latch.countDown();
                }
            });
            long waitSeconds = Math.max(5, timeout.toSeconds()) + 5;
            if (!latch.await(waitSeconds, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Model streaming timed out after " + waitSeconds + "s");
            }
            if (failure.get() != null) {
                Throwable err = failure.get();
                throw new IllegalStateException(err.getMessage() == null ? err.getClass().getSimpleName() : safeMessage(err), err);
            }
            ChatResponse response = completed.get();
            String raw = full.toString();
            if (raw.isBlank() && response != null && response.aiMessage() != null && response.aiMessage().text() != null) {
                raw = response.aiMessage().text();
            }
            if (raw.isBlank()) {
                throw new IllegalStateException("Model returned empty content while streaming");
            }
            TokenUsage usage = response == null ? null : response.tokenUsage();
            return new LlmResult(cleanContent(raw),
                    usage == null ? 0 : intVal(usage.inputTokenCount()),
                    usage == null ? 0 : intVal(usage.outputTokenCount()));
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while streaming model output", ie);
        } finally {
            limiter.release();
        }
    }

    private List<ChatMessage> buildMessages(String systemPrompt, String userPrompt) {
        List<ChatMessage> messages = new ArrayList<>();
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            messages.add(SystemMessage.from(systemPrompt));
        }
        messages.add(UserMessage.from(userPrompt == null ? "" : userPrompt));
        return messages;
    }

    private ChatModel buildChatModel(int maxTokensForCall) {
        OpenAiChatModel.OpenAiChatModelBuilder b = OpenAiChatModel.builder()
                .baseUrl(baseUrl)
                .apiKey(apiKeyOrPlaceholder())
                .modelName(model)
                .temperature(temperature)
                .maxTokens(maxTokensForCall)
                .timeout(timeout)
                .maxRetries(0)
                .logRequests(false)
                .logResponses(false);
        if (jsonMode) b.responseFormat("json_object");
        if (!effort.isBlank()) b.reasoningEffort(effort);
        return b.build();
    }

    private StreamingChatModel buildStreamingModel() {
        OpenAiStreamingChatModel.OpenAiStreamingChatModelBuilder b = OpenAiStreamingChatModel.builder()
                .baseUrl(baseUrl)
                .apiKey(apiKeyOrPlaceholder())
                .modelName(model)
                .temperature(temperature)
                .maxTokens(maxTokens)
                .timeout(timeout)
                .logRequests(false)
                .logResponses(false);
        if (jsonMode) b.responseFormat("json_object");
        if (!effort.isBlank()) b.reasoningEffort(effort);
        return b.build();
    }

    private String apiKeyOrPlaceholder() {
        return apiKey == null || apiKey.isBlank() ? LOCAL_PLACEHOLDER_KEY : apiKey;
    }

    private String safeMessage(Throwable e) {
        if (e == null) return "";
        String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        return LogRedactor.redact(msg, apiKey);
    }

    private static int intVal(Integer v) {
        return v == null ? 0 : Math.max(0, v);
    }

    private Semaphore limiter() {
        Semaphore local = concurrencyLimiter;
        if (local == null) {
            synchronized (this) {
                local = concurrencyLimiter;
                if (local == null) {
                    local = new Semaphore(Math.max(1, maxConcurrent), true);
                    concurrencyLimiter = local;
                }
            }
        }
        return local;
    }

    /** 从原始响应 JSON 中取 choices[0].message.content（保留给旧调用/单测）；真实调用已由 LangChain4j 解析 */
    String extractContent(String body) throws Exception {
        JsonNode j = om.readTree(body);
        String content = j.path("choices").path(0).path("message").path("content").asText(null);
        if (content == null) {
            throw new IllegalStateException("Model response is missing choices[0].message.content");
        }
        return cleanContent(content);
    }

    /** 清理可能的 ```json 代码围栏；截断/半截 JSON 交给各层解析器走修复流程 */
    static String cleanContent(String content) {
        if (content == null) return "";
        String c = content.trim();
        if (c.startsWith("```")) {
            int nl = c.indexOf('\n');
            if (nl > 0) c = c.substring(nl + 1);
            if (c.endsWith("```")) c = c.substring(0, c.length() - 3);
            c = c.trim();
        }
        // 兜底：截取第一个 { 到最后一个 }
        if (!c.startsWith("{")) {
            int a = c.indexOf('{'), b = c.lastIndexOf('}');
            if (a >= 0 && b > a) c = c.substring(a, b + 1);
        }
        return c;
    }
}
