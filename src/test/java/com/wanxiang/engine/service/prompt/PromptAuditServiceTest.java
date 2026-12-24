package com.wanxiang.engine.service.prompt;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.ai.LlmRuntimeConfig;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import com.wanxiang.engine.service.store.LocalFileStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PromptAuditServiceTest {

    @Test
    void promptAuditNeverContainsConfiguredApiKey(@TempDir Path dir) throws Exception {
        ObjectMapper om = new ObjectMapper();
        String key = "custom-prompt-audit-key-123456";
        LlmRuntimeConfig cfg = new LlmRuntimeConfig(om, dir.resolve("llm-settings.json").toString(),
                false, "https://api.deepseek.com/v1", key, "deepseek-chat", 60, true, "high", 0.7, 16384);
        ScenarioRuntimePaths paths = mock(ScenarioRuntimePaths.class);
        when(paths.auditDir()).thenReturn(dir);
        PromptAuditService svc = new PromptAuditService(paths, new LocalFileStore());
        ReflectionTestUtils.setField(svc, "enabled", true);
        ReflectionTestUtils.setField(svc, "runtimeConfig", cfg);

        svc.record(null, 1, "facts", "system " + key, "user Authorization: Bearer sk-pattern-123456",
                "response " + key, 10L, "error " + key);

        Path file = dir.resolve("prompts/turn-0001.txt");
        String content = Files.readString(file);
        assertFalse(content.contains(key));
        assertFalse(content.contains("sk-pattern-123456"));
        assertTrue(content.contains("***"));
    }
}
