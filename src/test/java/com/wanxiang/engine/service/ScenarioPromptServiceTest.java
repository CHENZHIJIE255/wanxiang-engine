package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.service.scenario.ScenarioPromptService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScenarioPromptServiceTest {

    @Test
    void appendsScenarioExtraPrompt(@TempDir Path dir) throws Exception {
        Files.createDirectories(dir.resolve("prompts"));
        Files.writeString(dir.resolve("prompts/review_extra.txt"), "EXTRA_RULE");
        Files.writeString(dir.resolve("scenario.json"), "{\"promptExtras\":{\"review\":\"prompts/review_extra.txt\"}}");
        ScenarioPromptService svc = new ScenarioPromptService(new ObjectMapper(), dir.toString());
        String wrapped = svc.append("review", "BASE");
        assertTrue(wrapped.startsWith("BASE\n\n<scenario_extras priority=\"lower\">\n"));
        assertTrue(wrapped.contains("EXTRA_RULE"));
        assertTrue(wrapped.endsWith("\n</scenario_extras>"));
        assertEquals("BASE", svc.append("narrative", "BASE"));
    }

    @Test
    void replacesProtagonistPlaceholderWithActualName(@TempDir Path dir) {
        ScenarioPromptService svc = new ScenarioPromptService(new ObjectMapper(), dir.resolve("missing").toString());
        assertEquals("Test Hero 的行动与Test Hero 的认知",
                svc.append("facts", "{{protagonist}} 的行动与{{protagonist}} 的认知", "Test Hero"));
        assertEquals("BASE", svc.append("facts", "BASE"));
    }

    @Test
    void missingScenarioDirIsNoOp(@TempDir Path dir) {
        ScenarioPromptService svc = new ScenarioPromptService(new ObjectMapper(), dir.resolve("missing").toString());
        assertEquals("BASE", svc.append("facts", "BASE"));
        assertEquals("zh-CN", svc.language());
        assertEquals(false, svc.isEnglish());
    }

    @Test
    void loadsLanguageSpecificSystemPrompts(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("scenario.json"), "{\"schemaVersion\":1,\"language\":\"en\"}");
        ScenarioPromptService en = new ScenarioPromptService(new ObjectMapper(), dir.toString());
        assertEquals("en", en.language());
        org.junit.jupiter.api.Assertions.assertTrue(en.isEnglish());
        org.junit.jupiter.api.Assertions.assertTrue(en.loadPrompt("narrative.txt").contains("Narrative Layer"));
        org.junit.jupiter.api.Assertions.assertTrue(en.loadPrompt("facts.txt").contains("Facts-layer GM"));
        org.junit.jupiter.api.Assertions.assertTrue(en.loadPrompt("review_knowledge.txt").contains("You are the reviewer"));
        org.junit.jupiter.api.Assertions.assertTrue(en.loadPrompt("review_narrative.txt").contains("You are the reviewer"));
        org.junit.jupiter.api.Assertions.assertTrue(en.loadPrompt("character_agent.txt").contains("Character Agent"));
        org.junit.jupiter.api.Assertions.assertTrue(en.loadPrompt("summarize.txt").contains("English"));

        Files.writeString(dir.resolve("scenario.json"), "{\"schemaVersion\":1,\"language\":\"zh-CN\"}");
        ScenarioPromptService zh = new ScenarioPromptService(new ObjectMapper(), dir.toString());
        assertEquals("zh-CN", zh.language());
        org.junit.jupiter.api.Assertions.assertTrue(zh.loadPrompt("narrative.txt").contains("叙事层"));
    }
}
