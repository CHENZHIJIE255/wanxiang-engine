package com.wanxiang.engine.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpenAiLlmServiceTest {

    private final OpenAiLlmService svc = new OpenAiLlmService(
            new ObjectMapper(), "http://localhost", "", "test-model",
            5, true, "", 0.7, 100);

    @Test
    void extractContentReturnsTruncatedJsonForPipelineRepair() throws Exception {
        String body = "{\"choices\":[{\"message\":{\"content\":\"{\\\"facts\\\":[{\\\"actor\\\":\\\"x\\\"\"}}]}";
        String content = svc.extractContent(body);
        assertEquals("{\"facts\":[{\"actor\":\"x\"", content);
    }

    @Test
    void extractContentStripsJsonFence() throws Exception {
        String body = "{\"choices\":[{\"message\":{\"content\":\"```json\\n{\\\"ok\\\":true}\\n```\"}}]}";
        assertEquals("{\"ok\":true}", svc.extractContent(body));
    }

    @Test
    void langChain4jChatRequestIncludesJsonModeAndParsesUsage() throws Exception {
        AtomicReference<String> requestBody = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requestBody.set(body);
            byte[] out = ("{\"id\":\"chatcmpl-test\",\"object\":\"chat.completion\",\"created\":1700000000,"
                    + "\"model\":\"test-model\",\"choices\":[{\"index\":0,\"message\":{\"role\":\"assistant\","
                    + "\"content\":\"```json\\n{\\\"ok\\\":true,\\\"text\\\":\\\"你好\\\"}\\n```\"},\"finish_reason\":\"stop\"}],"
                    + "\"usage\":{\"prompt_tokens\":11,\"completion_tokens\":7,\"total_tokens\":18}}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, out.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(out);
            }
        });
        server.setExecutor(Executors.newCachedThreadPool());
        server.start();
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
            OpenAiLlmService real = new OpenAiLlmService(new ObjectMapper(), baseUrl, "", "test-model",
                    5, true, "high", 0.3, 512);
            LlmResult res = real.chatDetailed("system prompt", "user prompt");
            assertEquals("{\"ok\":true,\"text\":\"你好\"}", res.content());
            assertEquals(11, res.promptTokens());
            assertEquals(7, res.completionTokens());
            String sent = requestBody.get();
            assertNotNull(sent);
            assertTrue(sent.contains("\"model\"") && sent.contains("\"test-model\""), sent);
            assertTrue(sent.contains("\"json_object\""), sent);
            assertTrue(sent.contains("\"reasoning_effort\"") && sent.contains("\"high\""), sent);
            assertTrue(sent.contains("system prompt"), sent);
            assertTrue(sent.contains("user prompt"), sent);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void langChain4jStreamingEmitsChunksAndReturnsFullContent() throws Exception {
        AtomicReference<String> requestBody = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requestBody.set(body);
            String sse = "data: {\"id\":\"chatcmpl-stream\",\"object\":\"chat.completion.chunk\",\"created\":1700000000,"
                    + "\"model\":\"test-model\",\"choices\":[{\"index\":0,\"delta\":{\"role\":\"assistant\","
                    + "\"content\":\"{\\\"narration\\\":\\\"你好\"},\"finish_reason\":null}]}\n\n"
                    + "data: {\"id\":\"chatcmpl-stream\",\"object\":\"chat.completion.chunk\",\"created\":1700000000,"
                    + "\"model\":\"test-model\",\"choices\":[{\"index\":0,\"delta\":{\"content\":\"，世界\\\"}\"},"
                    + "\"finish_reason\":\"stop\"}],\"usage\":{\"prompt_tokens\":5,\"completion_tokens\":3,\"total_tokens\":8}}\n\n"
                    + "data: [DONE]\n\n";
            byte[] out = sse.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/event-stream; charset=utf-8");
            exchange.sendResponseHeaders(200, out.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(out);
            }
        });
        server.setExecutor(Executors.newCachedThreadPool());
        server.start();
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
            OpenAiLlmService real = new OpenAiLlmService(new ObjectMapper(), baseUrl, "", "test-model",
                    5, true, "", 0.3, 512);
            List<String> tokens = new ArrayList<>();
            LlmResult res = real.chatStream("system", "user", null, tokens::add);
            assertEquals("{\"narration\":\"你好，世界\"}", res.content());
            assertEquals("{\"narration\":\"你好，世界\"}", String.join("", tokens));
            String sent = requestBody.get();
            assertNotNull(sent);
            assertTrue(sent.contains("\"stream\"") && sent.contains("true"), sent);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void nativeToolCallingSendsToolsAndParsesToolCallsAndResults() throws Exception {
        AtomicReference<String> firstRequest = new AtomicReference<>();
        AtomicReference<String> secondRequest = new AtomicReference<>();
        AtomicInteger calls = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            int n = calls.getAndIncrement();
            String json;
            if (n == 0) {
                firstRequest.set(body);
                json = "{\"id\":\"chatcmpl-tool\",\"object\":\"chat.completion\",\"created\":1700000000,"
                        + "\"model\":\"test-model\",\"choices\":[{\"index\":0,\"message\":{\"role\":\"assistant\","
                        + "\"content\":\"need to read\",\"tool_calls\":[{\"id\":\"call_1\",\"type\":\"function\","
                        + "\"function\":{\"name\":\"read_file\",\"arguments\":\"{\\\"file\\\":\\\"scenario.json\\\"}\"}}]},"
                        + "\"finish_reason\":\"tool_calls\"}],\"usage\":{\"prompt_tokens\":12,\"completion_tokens\":5,\"total_tokens\":17}}";
            } else {
                secondRequest.set(body);
                json = "{\"id\":\"chatcmpl-final\",\"object\":\"chat.completion\",\"created\":1700000000,"
                        + "\"model\":\"test-model\",\"choices\":[{\"index\":0,\"message\":{\"role\":\"assistant\","
                        + "\"content\":\"Done reading.\"},\"finish_reason\":\"stop\"}],"
                        + "\"usage\":{\"prompt_tokens\":20,\"completion_tokens\":4,\"total_tokens\":24}}";
            }
            byte[] out = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, out.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(out);
            }
        });
        server.setExecutor(Executors.newCachedThreadPool());
        server.start();
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
            OpenAiLlmService real = new OpenAiLlmService(new ObjectMapper(), baseUrl, "", "test-model",
                    5, true, "", 0.3, 512);
            ToolSpecification readSpec = ToolSpecification.builder()
                    .name("read_file")
                    .description("Read a draft file")
                    .parameters(JsonObjectSchema.builder().addStringProperty("file").required("file").build())
                    .build();
            LlmToolChatResult first = real.chatWithTools("system", List.of(LlmMessage.user("Read scenario.json")),
                    List.of(readSpec), "editor");
            assertEquals("need to read", first.content());
            assertEquals(1, first.toolCalls().size());
            LlmToolCall call = first.toolCalls().get(0);
            assertEquals("call_1", call.id());
            assertEquals("read_file", call.name());
            assertTrue(call.argumentsJson().contains("scenario.json"));
            assertEquals(12, first.promptTokens());
            assertEquals(5, first.completionTokens());
            String sent = firstRequest.get();
            assertNotNull(sent);
            assertTrue(sent.contains("\"tools\""), sent);
            assertTrue(sent.contains("\"read_file\""), sent);
            assertTrue(sent.contains("\"file\""), sent);
            assertFalse(sent.contains("\"response_format\""), "native tool calls must not force json_object mode: " + sent);

            List<LlmMessage> history = List.of(
                    LlmMessage.user("Read scenario.json"),
                    LlmMessage.assistant("need to read", List.of(new LlmToolCall("call_1", "read_file", "{\"file\":\"scenario.json\"}"))),
                    LlmMessage.tool("call_1", "read_file", "{\"content\":\"ok\"}", false));
            LlmToolChatResult second = real.chatWithTools("system", history, List.of(readSpec), "editor");
            assertEquals("Done reading.", second.content());
            assertFalse(second.hasToolCalls());
            assertEquals(20, second.promptTokens());
            String sent2 = secondRequest.get();
            assertNotNull(sent2);
            assertTrue(sent2.contains("\"tool_calls\""), sent2);
            String compact2 = sent2.replaceAll("\\s+", "");
            assertTrue(compact2.contains("\"tool_call_id\":\"call_1\""), sent2);
            assertTrue(compact2.contains("\"role\":\"tool\""), sent2);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void retriesWhenFirstResponseHasEmptyContent() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            int n = calls.getAndIncrement();
            String content = n == 0 ? "" : "recovered";
            String json = "{\"id\":\"chatcmpl-retry\",\"object\":\"chat.completion\",\"created\":1700000000,"
                    + "\"model\":\"test-model\",\"choices\":[{\"index\":0,\"message\":{\"role\":\"assistant\","
                    + "\"content\":\"" + content + "\"},\"finish_reason\":\"stop\"}],"
                    + "\"usage\":{\"prompt_tokens\":3,\"completion_tokens\":2,\"total_tokens\":5}}";
            byte[] out = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, out.length);
            try (OutputStream os = exchange.getResponseBody()) { os.write(out); }
        });
        server.setExecutor(Executors.newCachedThreadPool());
        server.start();
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
            OpenAiLlmService real = new OpenAiLlmService(new ObjectMapper(), baseUrl, "", "test-model",
                    5, true, "", 0.7, 100);
            LlmResult res = real.chatDetailed("system", "user");
            assertEquals("recovered", res.content());
            assertEquals(2, calls.get(), "空响应后应重试一次并成功");
        } finally {
            server.stop(0);
        }
    }

}
