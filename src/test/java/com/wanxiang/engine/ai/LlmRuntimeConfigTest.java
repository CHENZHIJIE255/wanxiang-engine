package com.wanxiang.engine.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class LlmRuntimeConfigTest {

    private final ObjectMapper om = new ObjectMapper();

    private LlmRuntimeConfig create(Path file, boolean mock, String baseUrl, String apiKey, String model) {
        return new LlmRuntimeConfig(om, file.toString(), mock, baseUrl, apiKey, model,
                60, true, "high", 0.7, 16384);
    }

    @Test
    void defaultsWithoutSettingsFileUseOfflineMockWhenKeyMissing(@TempDir Path dir) {
        LlmRuntimeConfig cfg = create(dir.resolve("llm-settings.json"), true, "https://api.openai.com/v1", "", "gpt-4o-mini");
        assertFalse(cfg.useRealModel());
        Map<String, Object> view = cfg.publicView();
        assertEquals(false, view.get("configured"));
        assertEquals(true, view.get("mock"));
        assertEquals(true, view.get("offline"));
        assertEquals(false, view.get("hasApiKey"));
        assertEquals("", view.get("apiKeyMasked"));
        // 离线 Mock 委托仍正常工作
        String out = cfg.chat("你是状态记录员。", "记录一下");
        assertTrue(out.contains("+10m"));
    }

    @Test
    void updatePersistsMaskedViewAndAppliesWithoutRestart(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("config/llm-settings.json");
        LlmRuntimeConfig cfg = create(file, true, "https://api.openai.com/v1", "", "gpt-4o-mini");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("offline", false);
        body.put("baseUrl", "https://api.deepseek.com/v1/");
        body.put("model", "deepseek-chat");
        body.put("apiKey", "sk-test-secret-123456789");
        body.put("timeoutSeconds", 90);
        body.put("webSearchEnabled", true);
        body.put("webSearchUrl", "https://www.bing.com/search?format=rss&q={query}");
        body.put("characterMaxTokens", 5000);
        body.put("factsMaxTokens", 8000);
        body.put("narrativeMaxTokens", 4000);
        body.put("recorderMaxTokens", 4500);
        body.put("reviewerMaxTokens", 12000);
        Map<String, Object> view = cfg.update(body);

        assertEquals(true, view.get("configured"));
        assertEquals(true, view.get("useRealModel"));
        assertEquals(false, view.get("mock"));
        assertEquals("https://api.deepseek.com/v1", view.get("baseUrl"));
        assertEquals("deepseek-chat", view.get("model"));
        assertEquals(true, view.get("hasApiKey"));
        assertEquals("sk-****6789", view.get("apiKeyMasked"));
        assertFalse(String.valueOf(view).contains("sk-test-secret-123456789"));
        assertEquals(90, view.get("timeoutSeconds"));
        assertEquals(5000, view.get("characterMaxTokens"));
        assertEquals(8000, view.get("factsMaxTokens"));
        assertEquals(4000, view.get("narrativeMaxTokens"));
        assertEquals(4500, view.get("recorderMaxTokens"));
        assertEquals(12000, view.get("reviewerMaxTokens"));
        assertEquals(true, view.get("webSearchEnabled"));
        assertTrue(cfg.isWebSearchEnabled());
        assertTrue(cfg.getWebSearchUrl().contains("bing.com"));
        assertTrue(cfg.useRealModel());
        assertTrue(Files.isRegularFile(file));
        String persisted = Files.readString(file);
        assertTrue(persisted.contains("sk-test-secret-123456789"));
        assertTrue(persisted.contains("\"webSearchEnabled\" : true"));

        // 新实例读取本地文件后立即生效
        LlmRuntimeConfig reloaded = create(file, true, "https://api.openai.com/v1", "", "gpt-4o-mini");
        assertTrue(reloaded.useRealModel());
        assertEquals("deepseek-chat", reloaded.current().getModel());
        assertEquals("sk-test-secret-123456789", reloaded.current().getApiKey());
        assertTrue(reloaded.isWebSearchEnabled());
        assertEquals(5000, reloaded.current().getCharacterMaxTokens());
        assertEquals(8000, reloaded.current().getFactsMaxTokens());
        assertEquals(4000, reloaded.current().getNarrativeMaxTokens());
        assertEquals(4500, reloaded.current().getRecorderMaxTokens());
        assertEquals(12000, reloaded.current().getReviewerMaxTokens());
    }

    @Test
    void blankKeyKeepsExistingKeyAndClearOrOfflineDisablesRealModel(@TempDir Path dir) {
        Path file = dir.resolve("llm-settings.json");
        LlmRuntimeConfig cfg = create(file, false, "https://api.deepseek.com/v1", "sk-existing-key-9999", "deepseek-chat");
        assertTrue(cfg.useRealModel());

        Map<String, Object> keep = new LinkedHashMap<>();
        keep.put("offline", false);
        keep.put("model", "deepseek-reasoner");
        keep.put("apiKey", "");
        Map<String, Object> view = cfg.update(keep);
        assertEquals("sk-existing-key-9999", cfg.current().getApiKey());
        assertEquals("deepseek-reasoner", view.get("model"));
        assertTrue(cfg.useRealModel());

        Map<String, Object> clear = new LinkedHashMap<>();
        clear.put("offline", true);
        clear.put("clearApiKey", true);
        Map<String, Object> cleared = cfg.update(clear);
        assertEquals("", cfg.current().getApiKey());
        assertFalse(cfg.useRealModel());
        assertEquals(false, cleared.get("configured"));
        assertEquals(true, cleared.get("offline"));
    }

    @Test
    void editorProfileOverridesOnlyApplyToEditorPurpose(@TempDir Path dir) {
        Path file = dir.resolve("llm-settings.json");
        LlmRuntimeConfig cfg = create(file, false, "https://api.deepseek.com/v1", "sk-existing-key-9999", "deepseek-chat");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("offline", false);
        body.put("effort", "high");
        body.put("temperature", 0.7);
        body.put("maxTokens", 8192);
        body.put("editorProfileEnabled", true);
        body.put("editorModel", "deepseek-reasoner");
        body.put("editorEffort", "max");
        body.put("editorTemperature", 0.35);
        body.put("editorMaxTokens", 16384);
        Map<String, Object> view = cfg.update(body);
        assertEquals(true, view.get("editorProfileEnabled"));
        LlmRuntimeConfig.Settings base = cfg.current();
        LlmRuntimeConfig.Settings game = cfg.effective(base, null);
        assertEquals("deepseek-chat", game.getModel());
        assertEquals("high", game.getEffort());
        assertEquals(0.7, game.getTemperature(), 0.001);
        assertEquals(8192, game.getMaxTokens());
        LlmRuntimeConfig.Settings editor = cfg.effective(base, "editor");
        assertEquals("deepseek-reasoner", editor.getModel());
        assertEquals("max", editor.getEffort());
        assertEquals(0.35, editor.getTemperature(), 0.001);
        assertEquals(16384, editor.getMaxTokens());

        // 持久化后可重新加载
        LlmRuntimeConfig reloaded = create(file, true, "https://api.openai.com/v1", "", "gpt-4o-mini");
        assertEquals(true, reloaded.current().isEditorProfileEnabled());
        assertEquals("deepseek-reasoner", reloaded.effective(reloaded.current(), "editor").getModel());
        assertEquals(0.35, reloaded.effective(reloaded.current(), "editor").getTemperature(), 0.001);
    }

    @Test
    void validationRejectsMissingKeyOrInvalidBaseUrl(@TempDir Path dir) {
        LlmRuntimeConfig cfg = create(dir.resolve("llm-settings.json"), true, "https://api.openai.com/v1", "", "gpt-4o-mini");
        Map<String, Object> noKey = new LinkedHashMap<>();
        noKey.put("offline", false);
        IllegalArgumentException e1 = assertThrows(IllegalArgumentException.class, () -> cfg.update(noKey));
        assertTrue(e1.getMessage().contains("API key is required"));

        Map<String, Object> badUrl = new LinkedHashMap<>();
        badUrl.put("offline", true);
        badUrl.put("baseUrl", "ftp://example.com");
        IllegalArgumentException e2 = assertThrows(IllegalArgumentException.class, () -> cfg.update(badUrl));
        assertTrue(e2.getMessage().contains("http"));
    }

    @Test
    void localEndpointAllowsBlankKeyAndProviderPersists(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("llm-settings.json");
        LlmRuntimeConfig cfg = create(file, true, "https://api.openai.com/v1", "", "gpt-4o-mini");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("offline", false);
        body.put("provider", "ollama");
        body.put("baseUrl", "http://localhost:11434/v1");
        body.put("model", "qwen2.5:7b");
        Map<String, Object> view = cfg.update(body);
        assertEquals(true, view.get("configured"));
        assertEquals(true, view.get("useRealModel"));
        assertEquals("ollama", view.get("provider"));
        assertEquals(true, view.get("localBaseUrl"));
        assertEquals(false, view.get("hasApiKey"));
        assertTrue(LlmRuntimeConfig.isLocalBaseUrl("http://127.0.0.1:1234/v1"));
        assertTrue(LlmRuntimeConfig.isLocalBaseUrl("http://192.168.1.20:11434/v1"));
        assertFalse(LlmRuntimeConfig.isLocalBaseUrl("https://api.deepseek.com/v1"));

        LlmRuntimeConfig reloaded = create(file, true, "https://api.openai.com/v1", "", "gpt-4o-mini");
        assertEquals("ollama", reloaded.current().getProvider());
        assertTrue(reloaded.useRealModel());
        assertTrue(LlmRuntimeConfig.providerPresets().stream().anyMatch(p -> "ollama".equals(p.get("id"))));
        assertTrue(LlmRuntimeConfig.providerPresets().stream().anyMatch(p -> "deepseek".equals(p.get("id"))));
        assertTrue(LlmRuntimeConfig.providerPresets().stream().anyMatch(p -> "openrouter".equals(p.get("id"))));
    }

    @Test
    void localWithoutKeyStillRejectedWhenSwitchingToRemoteBase(@TempDir Path dir) {
        LlmRuntimeConfig cfg = create(dir.resolve("llm-settings.json"), true, "http://localhost:11434/v1", "", "qwen");
        Map<String, Object> local = new LinkedHashMap<>();
        local.put("offline", false);
        local.put("provider", "ollama");
        local.put("baseUrl", "http://localhost:11434/v1");
        local.put("model", "qwen2.5:7b");
        cfg.update(local);

        Map<String, Object> remote = new LinkedHashMap<>();
        remote.put("provider", "deepseek");
        remote.put("baseUrl", "https://api.deepseek.com/v1");
        remote.put("model", "deepseek-chat");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> cfg.update(remote));
        assertTrue(e.getMessage().contains("API key is required"));
    }
}
