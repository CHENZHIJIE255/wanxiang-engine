package com.wanxiang.engine.support;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class LogRedactorTest {

    @Test
    void redactsCommonApiKeyFormatsAndExactConfiguredKey() {
        String key = "my-custom-gateway-token-12345";
        String text = "Authorization: Bearer sk-abcdef1234567890 apiKey=my-custom-gateway-token-12345 "
                + "url=https://user:pass@example.com/v1?api_key=sk-query-secret";
        String redacted = LogRedactor.redact(text, key);
        assertFalse(redacted.contains("sk-abcdef1234567890"));
        assertFalse(redacted.contains(key));
        assertFalse(redacted.contains("sk-query-secret"));
        assertFalse(redacted.contains("user:pass"));
        assertTrue(redacted.contains("***"));
    }

    @Test
    void redactsSensitiveContextKeysRecursively() {
        Object out = LogRedactor.redactValue(Map.of(
                "apiKey", "sk-ctx-secret-999999",
                "nested", Map.of("authorization", "Bearer abcdef123456", "model", "deepseek-chat"),
                "list", List.of("token=abc123", "normal")));
        String s = String.valueOf(out);
        assertFalse(s.contains("sk-ctx-secret-999999"));
        assertFalse(s.contains("abcdef123456"));
        assertFalse(s.contains("token=abc123"));
        assertTrue(s.contains("deepseek-chat"));
        assertTrue(s.contains("normal"));
    }
}
