package com.wanxiang.engine.editor.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wanxiang.engine.editor.draft.DraftService;
import com.wanxiang.engine.editor.protocol.ToolOutcome;
import com.wanxiang.engine.service.LocalLogService;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import com.wanxiang.engine.service.store.LocalFileStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** 引擎百科只读工具与校验联动回归。 */
class EditorHandbookToolsTest {

    private final ObjectMapper om = new ObjectMapper();
    private DraftService draftService;
    private EditorToolDispatcher dispatcher;
    private String enDraftId;
    private String zhDraftId;

    @BeforeEach
    void setUp(@TempDir java.nio.file.Path dir) throws Exception {
        ScenarioRuntimePaths paths = new ScenarioRuntimePaths(dir.resolve("scenarios").toString(), dir.resolve("runtime").toString());
        LocalLogService logs = new LocalLogService(om, new LocalFileStore());
        ReflectionTestUtils.setField(logs, "logsDir", dir.resolve("logs").toString());
        draftService = new DraftService(paths, om, logs);
        dispatcher = new EditorToolDispatcher(draftService, om, new EditorWebSearchService(om));
        enDraftId = String.valueOf(draftService.createDraft(Map.of("mode", "blank", "name", "EN Draft", "language", "en")).get("draftId"));
        zhDraftId = String.valueOf(draftService.createDraft(Map.of("mode", "blank", "name", "中文草稿", "language", "zh-CN")).get("draftId"));
    }

    private ToolOutcome exec(String draftId, String tool, Map<String, Object> args) {
        return dispatcher.execute(draftId, tool, args, false, "", null);
    }

    @Test
    void indexSearchDocAndDescribeFieldAreReadOnly() {
        int revisionBefore = draftService.readMeta(enDraftId).getRevision();

        ToolOutcome index = exec(enDraftId, "engine_index", Map.of("category", "field", "query", "lockedUntil", "limit", 10));
        assertTrue(index.ok, index.result);
        assertTrue(index.result.contains("ENGINE HANDBOOK INDEX"), index.result);
        assertTrue(index.result.contains("fields.world.fact.lockedUntil"), index.result);
        assertTrue(index.result.contains("categories:"), index.result);

        ToolOutcome errorIndex = exec(enDraftId, "engine_index", Map.of("category", "error", "limit", 5));
        assertTrue(errorIndex.ok, errorIndex.result);
        assertTrue(errorIndex.result.contains("[error]"), errorIndex.result);
        assertTrue(errorIndex.result.contains("errors."), errorIndex.result);

        ToolOutcome badCategory = exec(enDraftId, "engine_index", Map.of("category", "nope"));
        assertFalse(badCategory.ok);
        assertEquals("INVALID_CATEGORY", badCategory.errorCode);

        ToolOutcome search = exec(enDraftId, "engine_search", Map.of("query", "lockedUntil", "limit", 5));
        assertTrue(search.ok, search.result);
        assertTrue(search.result.contains("fields.world.fact.lockedUntil"), search.result);
        assertTrue(search.result.contains("Use engine_doc"), search.result);

        ToolOutcome missingQuery = exec(enDraftId, "engine_search", Map.of());
        assertFalse(missingQuery.ok);
        assertEquals("MISSING_ARGUMENT", missingQuery.errorCode);

        ToolOutcome noMatch = exec(enDraftId, "engine_search", Map.of("query", "no-such-handbook-term-xyz"));
        assertTrue(noMatch.ok, noMatch.result);
        assertTrue(noMatch.result.contains("No handbook entries matched"), noMatch.result);

        ToolOutcome doc = exec(enDraftId, "engine_doc", Map.of("id", "fields.world.fact.lockedUntil"));
        assertTrue(doc.ok, doc.result);
        assertTrue(doc.result.contains("id: fields.world.fact.lockedUntil"), doc.result);
        assertTrue(doc.result.contains("summary:"), doc.result);
        assertTrue(doc.result.contains("limits:"), doc.result);
        assertTrue(doc.result.contains("consequences:"), doc.result);
        assertTrue(doc.result.contains("related:"), doc.result);
        assertTrue(doc.result.contains("errorCodes:"), doc.result);
        assertTrue(doc.result.contains("stage: world_skeleton"), doc.result);

        ToolOutcome errorDoc = exec(enDraftId, "engine_doc", Map.of("id", "unknown_field"));
        assertTrue(errorDoc.ok, errorDoc.result);
        assertTrue(errorDoc.result.contains("id: errors.unknown_field"), errorDoc.result);
        assertTrue(errorDoc.result.contains("severity: error"), errorDoc.result);

        ToolOutcome ambiguous = exec(enDraftId, "engine_doc", Map.of("id", "name"));
        assertFalse(ambiguous.ok);
        assertEquals("AMBIGUOUS_ID", ambiguous.errorCode);
        assertTrue(ambiguous.result.contains("fields."), ambiguous.result);

        ToolOutcome notFound = exec(enDraftId, "engine_doc", Map.of("id", "fields.nope.nothing"));
        assertFalse(notFound.ok);
        assertEquals("ENTRY_NOT_FOUND", notFound.errorCode);

        ToolOutcome describe = exec(enDraftId, "describe_field", Map.of("field", "lockedUntil"));
        assertTrue(describe.ok, describe.result);
        assertTrue(describe.result.contains("id: fields.world.fact.lockedUntil"), describe.result);
        assertTrue(describe.result.contains("Field summary:"), describe.result);

        ToolOutcome qualified = exec(enDraftId, "describe_field", Map.of("owner", "scenario", "field", "playerId"));
        assertTrue(qualified.ok, qualified.result);
        assertTrue(qualified.result.contains("id: fields.scenario.playerId"), qualified.result);

        ToolOutcome ambiguousField = exec(enDraftId, "describe_field", Map.of("field", "name"));
        assertFalse(ambiguousField.ok);
        assertEquals("AMBIGUOUS_FIELD", ambiguousField.errorCode);
        assertTrue(ambiguousField.result.contains("world.region.name"), ambiguousField.result);

        ToolOutcome missingField = exec(enDraftId, "describe_field", Map.of("field", "noSuchFieldXyz"));
        assertFalse(missingField.ok);
        assertEquals("FIELD_NOT_FOUND", missingField.errorCode);

        assertEquals(revisionBefore, draftService.readMeta(enDraftId).getRevision(), "handbook tools must be read-only");
    }

    @Test
    void localeFollowsDraftLanguageAndAcceptsOverride() {
        ToolOutcome en = exec(enDraftId, "engine_doc", Map.of("id", "fields.scenario.language"));
        assertTrue(en.ok, en.result);
        assertTrue(en.result.contains("Primary scenario language"), en.result);
        assertFalse(en.result.contains("剧本主语言"), en.result);

        ToolOutcome zh = exec(zhDraftId, "engine_doc", Map.of("id", "fields.scenario.language"));
        assertTrue(zh.ok, zh.result);
        assertTrue(zh.result.contains("剧本主语言"), zh.result);
        assertFalse(zh.result.contains("Primary scenario language"), zh.result);

        ToolOutcome forcedEn = exec(zhDraftId, "engine_doc", Map.of("id", "fields.scenario.language", "locale", "en"));
        assertTrue(forcedEn.ok, forcedEn.result);
        assertTrue(forcedEn.result.contains("Primary scenario language"), forcedEn.result);

        ToolOutcome zhSearch = exec(zhDraftId, "engine_search", Map.of("query", "剧情锁", "limit", 5));
        assertTrue(zhSearch.ok, zhSearch.result);
        assertTrue(zhSearch.result.contains("fields.world.fact.lockedUntil"), zhSearch.result);
    }

    @Test
    void validateScenarioOutputLinksHandbookIdsAndRelatedDocs() throws Exception {
        String original = String.valueOf(draftService.readFile(enDraftId, "scenario.json").get("content"));
        ObjectNode manifest = (ObjectNode) om.readTree(original);
        manifest.put("typoField", 1);
        draftService.writeFile(enDraftId, "scenario.json", om.writerWithDefaultPrettyPrinter().writeValueAsString(manifest) + "\n", "manual", "test");

        ToolOutcome outcome = exec(enDraftId, "validate_scenario", Map.of());
        assertTrue(outcome.ok, outcome.result);
        JsonNode result = om.readTree(outcome.result);
        assertFalse(result.path("valid").asBoolean(true));
        assertTrue(result.has("handbookHint"), outcome.result);
        JsonNode unknown = null;
        for (JsonNode issue : result.path("errors")) {
            if ("unknown_field".equals(issue.path("code").asText())) {
                unknown = issue;
                break;
            }
        }
        assertNotNull(unknown, outcome.result);
        assertEquals("errors.unknown_field", unknown.path("handbook").asText());
        assertEquals("scenario.json", unknown.path("path").asText());
        assertTrue(unknown.path("relatedDocs").isArray());
        assertTrue(unknown.path("relatedDocs").toString().contains("rules.unknown_fields"), unknown.toString());

        ToolOutcome summary = exec(enDraftId, "validate_scenario", Map.of("summaryOnly", true));
        assertTrue(summary.ok, summary.result);
        JsonNode summaryJson = om.readTree(summary.result);
        assertTrue(summaryJson.path("errorCodes").has("unknown_field"), summary.result);
    }

    @Test
    void unknownToolMessageListsCatalogNamesWithoutDrift() {
        ToolOutcome outcome = exec(enDraftId, "no_such_tool", Map.of());
        assertFalse(outcome.ok);
        assertEquals("UNKNOWN_TOOL", outcome.errorCode);
        for (String name : EditorToolCatalog.toolNames(false)) {
            assertTrue(outcome.result.contains(name), "unknown-tool message missing " + name + ": " + outcome.result);
        }
    }
}
