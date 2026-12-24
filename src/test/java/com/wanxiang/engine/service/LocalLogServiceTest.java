package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.ai.LlmRuntimeConfig;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class LocalLogServiceTest {

    @Test
    void writesStructuredErrorAndActivityLogsToLocalDirectory(@TempDir Path dir) throws Exception {
        LocalLogService svc = new LocalLogService(new ObjectMapper(), new com.wanxiang.engine.service.store.LocalFileStore());
        ReflectionTestUtils.setField(svc, "logsDir", dir.toString());
        svc.error("api", "Bad request test", new IllegalArgumentException("bad input"),
                Map.of("httpStatus", 400, "method", "POST", "path", "/api/test"));
        svc.warn("api", "Not found test", Map.of("httpStatus", 404));
        svc.activity("scenario", "open", Map.of("scenarioId", "demo"));

        assertTrue(Files.list(dir).anyMatch(p -> p.getFileName().toString().startsWith("error-")));
        assertTrue(Files.list(dir).anyMatch(p -> p.getFileName().toString().startsWith("activity-")));
        List<Map<String, Object>> errors = svc.recentErrors(10);
        assertEquals(2, errors.size());
        assertEquals("Bad request test", errors.get(0).get("message"));
        assertEquals(400, ((Number) errors.get(0).get("httpStatus")).intValue());
        assertTrue(String.valueOf(errors.get(0).get("stack")).contains("IllegalArgumentException"));
        assertEquals("Not found test", errors.get(1).get("message"));
        assertFalse(String.valueOf(errors.get(1)).contains("stack"));
    }

    @Test
    void neverWritesApiKeysToErrorOrActivityLogs(@TempDir Path dir) throws Exception {
        ObjectMapper om = new ObjectMapper();
        LocalLogService svc = new LocalLogService(om, new com.wanxiang.engine.service.store.LocalFileStore());
        ReflectionTestUtils.setField(svc, "logsDir", dir.toString());
        String configuredKey = "custom-gateway-token-987654321";
        LlmRuntimeConfig cfg = new LlmRuntimeConfig(om, dir.resolve("llm-settings.json").toString(),
                false, "https://api.deepseek.com/v1", configuredKey, "deepseek-chat", 60, true, "high", 0.7, 16384);
        ReflectionTestUtils.setField(svc, "runtimeConfig", cfg);

        svc.error("api", "upstream failed with key " + configuredKey + " and sk-pattern-123456789",
                new IllegalStateException("Bearer abcdef123456 " + configuredKey),
                Map.of("apiKey", configuredKey, "detail", "token=secret-token-123"));
        svc.activity("settings", "save_llm", Map.of("baseUrl", "https://user:pass@example.com/v1?api_key=" + configuredKey,
                "hasApiKey", true));

        String errors = Files.readString(Files.list(dir).filter(p -> p.getFileName().toString().startsWith("error-")).findFirst().orElseThrow());
        String activity = Files.readString(Files.list(dir).filter(p -> p.getFileName().toString().startsWith("activity-")).findFirst().orElseThrow());
        for (String content : List.of(errors, activity)) {
            assertFalse(content.contains(configuredKey));
            assertFalse(content.contains("sk-pattern-123456789"));
            assertFalse(content.contains("abcdef123456"));
            assertFalse(content.contains("secret-token-123"));
            assertFalse(content.contains("user:pass"));
            assertTrue(content.contains("***"));
        }
    }

    @Test
    void prunesExpiredJsonlLogsAndCarriesRequestIdFromMdc(@TempDir Path dir) throws Exception {
        ObjectMapper om = new ObjectMapper();
        LocalLogService svc = new LocalLogService(om, new com.wanxiang.engine.service.store.LocalFileStore());
        ReflectionTestUtils.setField(svc, "logsDir", dir.toString());
        ReflectionTestUtils.setField(svc, "retentionDays", 7);
        LocalDate today = LocalDate.now();
        Path oldError = dir.resolve("error-" + today.minusDays(10) + ".log");
        Path oldActivity = dir.resolve("activity-" + today.minusDays(8) + ".log");
        Path recentError = dir.resolve("error-" + today.minusDays(2) + ".log");
        Path unrelated = dir.resolve("other.log");
        Files.writeString(oldError, "{}\n");
        Files.writeString(oldActivity, "{}\n");
        Files.writeString(recentError, "{}\n");
        Files.writeString(unrelated, "keep\n");

        MDC.put("requestId", "req-test-123");
        try {
            svc.activity("test", "check", Map.of("ok", true));
        } finally {
            MDC.remove("requestId");
        }
        assertFalse(Files.exists(oldError), "超过保留天数的 error JSONL 应清理");
        assertFalse(Files.exists(oldActivity), "超过保留天数的 activity JSONL 应清理");
        assertTrue(Files.exists(recentError));
        assertTrue(Files.exists(unrelated));
        String current = Files.readString(dir.resolve("activity-" + today + ".log"));
        assertTrue(current.contains("\"requestId\":\"req-test-123\""), current);
    }

}
