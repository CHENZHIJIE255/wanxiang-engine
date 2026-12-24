package com.wanxiang.engine.editor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.editor.draft.DraftMentionService;
import com.wanxiang.engine.editor.draft.DraftService;
import com.wanxiang.engine.service.LocalLogService;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class DraftMentionServiceTest {

    private final ObjectMapper om = new ObjectMapper();
    private DraftService draftService;
    private DraftMentionService mentionService;
    private String draftId;

    @BeforeEach
    void setUp(@TempDir Path dir) throws Exception {
        ScenarioRuntimePaths paths = new ScenarioRuntimePaths(dir.resolve("scenarios").toString(), "", dir.resolve("runtime").toString(), "", "", "");
        LocalLogService logs = new LocalLogService(om, new com.wanxiang.engine.service.store.LocalFileStore());
        ReflectionTestUtils.setField(logs, "logsDir", dir.resolve("logs").toString());
        draftService = new DraftService(paths, om, logs);
        mentionService = new DraftMentionService(draftService, om);
        draftId = String.valueOf(draftService.createDraft(Map.of("mode", "blank", "name", "Mention Draft", "language", "en")).get("draftId"));
        draftService.scaffold(draftId, Map.of("kind", "region", "id", "r_harbor", "name", "Harbor",
                "description", "Foggy docks with old cranes.", "commonKnowledge", "Dockers distrust strangers."));
        draftService.scaffold(draftId, Map.of("kind", "character", "id", "c_maria", "name", "Maria",
                "role", "Dockmaster", "control", "AI", "secrets", "She hides the cargo ledger."));
        draftService.addReference(draftId, "notes.md", "Harbor bell rings at dusk.".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    @Test
    void optionsListCategoriesAndDynamicEntities() {
        List<Map<String, Object>> options = mentionService.listOptions(draftId);
        assertTrue(options.stream().anyMatch(o -> "world".equals(o.get("type"))));
        assertTrue(options.stream().anyMatch(o -> "characters".equals(o.get("type"))));
        assertTrue(options.stream().anyMatch(o -> "region".equals(o.get("type")) && "r_harbor".equals(o.get("id"))));
        assertTrue(options.stream().anyMatch(o -> "character".equals(o.get("type")) && "c_maria".equals(o.get("id"))));
    }

    @Test
    void mentionContextOnlyIncludesSelectedDomain() {
        String worldCtx = mentionService.buildMentionContext(draftId, List.of(Map.of("type", "world")));
        assertTrue(worldCtx.contains("[ATTACHED @MENTIONS — SCOPED CONTEXT]"));
        assertTrue(worldCtx.contains("Harbor"));
        assertFalse(worldCtx.contains("She hides the cargo ledger."), "only world context should be attached");

        String charCtx = mentionService.buildMentionContext(draftId, List.of(Map.of("type", "character", "id", "c_maria")));
        assertTrue(charCtx.contains("@角色:c_maria"));
        assertTrue(charCtx.contains("She hides the cargo ledger."));
        assertTrue(charCtx.contains("Dockmaster"));

        String regionCtx = mentionService.buildMentionContext(draftId, List.of(Map.of("type", "region", "id", "r_harbor")));
        assertTrue(regionCtx.contains("Dockers distrust strangers."));
        assertTrue(regionCtx.contains("Foggy docks with old cranes."));

        String refCtx = mentionService.buildMentionContext(draftId, List.of(Map.of("type", "references")));
        assertTrue(refCtx.contains("Harbor bell rings at dusk."));

        String valCtx = mentionService.buildMentionContext(draftId, List.of(Map.of("type", "validation")));
        assertTrue(valCtx.contains("errors="));

        String fileCtx = mentionService.buildMentionContext(draftId, List.of(Map.of("type", "file", "id", "scenario.json")));
        assertTrue(fileCtx.contains("Mention Draft"));
    }

    @Test
    void sanitizeFiltersUnknownTypesAndCapsCount() {
        List<Map<String, Object>> clean = mentionService.sanitizeMentions(List.of(
                Map.of("type", "characters", "id", "ignored"),
                Map.of("type", "hack", "id", "x"),
                Map.of("type", "character", "id", "c_maria"),
                Map.of("type", "character", "id", "c_maria")));
        assertEquals(2, clean.size());
        assertEquals("", clean.get(0).get("id"));
        assertEquals("c_maria", clean.get(1).get("id"));
    }
}
