package com.wanxiang.engine.editor;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.editor.draft.DraftMeta;
import com.wanxiang.engine.editor.draft.DraftService;
import com.wanxiang.engine.scenario.ValidationResult;
import com.wanxiang.engine.service.LocalLogService;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class DraftServiceTest {

    private final ObjectMapper om = new ObjectMapper();
    private Path temp;
    private Path libraryRoot;
    private Path runtimeRoot;
    private ScenarioRuntimePaths paths;
    private DraftService svc;

    @BeforeEach
    void setUp(@TempDir Path dir) throws Exception {
        temp = dir;
        libraryRoot = dir.resolve("scenarios");
        runtimeRoot = dir.resolve("runtime");
        Files.createDirectories(libraryRoot);
        Files.createDirectories(runtimeRoot);
        paths = new ScenarioRuntimePaths(libraryRoot.toString(), "", runtimeRoot.toString(), "", "", "");
        LocalLogService logs = new LocalLogService(om, new com.wanxiang.engine.service.store.LocalFileStore());
        ReflectionTestUtils.setField(logs, "logsDir", dir.resolve("logs").toString());
        svc = new DraftService(paths, om, logs);
        copyTree(Paths.get("scenarios/timecop_1924"), libraryRoot.resolve("base"));
        // 隐藏文件/运行数据都不应被复制进草稿
        Files.writeString(libraryRoot.resolve("base/.hidden-note"), "hidden", StandardCharsets.UTF_8);
        Files.writeString(libraryRoot.resolve("base/world/.hidden.md"), "hidden", StandardCharsets.UTF_8);
        Files.createDirectories(runtimeRoot.resolve("base/overrides/characters/c_k2m8p3qd"));
        Files.writeString(runtimeRoot.resolve("base/overrides/characters/c_k2m8p3qd/public.json"), "{}", StandardCharsets.UTF_8);
        Files.createDirectories(runtimeRoot.resolve("base/saves/current"));
        Files.writeString(runtimeRoot.resolve("base/saves/current/save_state.json"), "[]", StandardCharsets.UTF_8);
    }

    @Test
    void migratesMissingDraftFormatVersionAndRejectsFuture() throws Exception {
        Map<String, Object> res = svc.createDraft(Map.of("mode", "blank", "name", "Legacy Draft"));
        String draftId = String.valueOf(res.get("draftId"));
        Path metaFile = paths.draftDir(draftId).resolve(".draft.json");
        com.fasterxml.jackson.databind.node.ObjectNode node =
                (com.fasterxml.jackson.databind.node.ObjectNode) om.readTree(metaFile.toFile());
        node.remove("formatVersion");
        Files.writeString(metaFile, om.writeValueAsString(node));
        DraftMeta migrated = svc.readMeta(draftId);
        assertEquals(DraftMeta.CURRENT_FORMAT_VERSION, migrated.getFormatVersion());

        node.put("formatVersion", DraftMeta.CURRENT_FORMAT_VERSION + 1);
        Files.writeString(metaFile, om.writeValueAsString(node));
        assertThrows(IllegalArgumentException.class, () -> svc.readMeta(draftId));
    }

    @Test
    void blankDraftHasRunnableSkeletonAndPassesStructuredValidation() throws Exception {
        Map<String, Object> res = svc.createDraft(Map.of("mode", "blank", "name", "Blank One", "language", "en"));
        String draftId = String.valueOf(res.get("draftId"));
        assertTrue(draftId.startsWith("d_"));
        DraftMeta meta = svc.readMeta(draftId);
        assertEquals("Blank One", meta.getName());
        assertEquals("en", meta.getLanguage());
        assertEquals(0, meta.getRevision());
        ValidationResult validation = svc.validate(draftId);
        assertTrue(validation.isValid(), () -> "errors=" + validation.getErrors());
        assertTrue(Files.exists(paths.draftDir(draftId).resolve(".draft.json")));
        assertTrue(Files.exists(paths.draftDir(draftId).resolve(".revisions/0/scenario.json")));
        assertEquals(1, svc.listDrafts().size());
    }

    @Test
    void copyDraftOnlyCopiesStaticVisibleFilesAndNeverTouchesSource() throws Exception {
        Map<String, Object> res = svc.createDraft(Map.of("mode", "copy", "sourceId", "base", "name", "Copied"));
        String draftId = String.valueOf(res.get("draftId"));
        DraftMeta meta = svc.readMeta(draftId);
        assertEquals("Copied", meta.getName());
        assertEquals("base", meta.getSourceScenarioId());
        Path draftDir = paths.draftDir(draftId);
        assertFalse(Files.exists(draftDir.resolve(".hidden-note")));
        assertFalse(Files.exists(draftDir.resolve("world/.hidden.md")));
        assertFalse(Files.exists(draftDir.resolve("saves")));
        assertFalse(Files.exists(draftDir.resolve("overrides")));
        ValidationResult validation = svc.validate(draftId);
        assertTrue(validation.isValid(), () -> "errors=" + validation.getErrors());

        String originalManifest = Files.readString(libraryRoot.resolve("base/scenario.json"), StandardCharsets.UTF_8);
        svc.writeFile(draftId, "world/overview.md", "CHANGED", "manual", "test");
        assertEquals(originalManifest, Files.readString(libraryRoot.resolve("base/scenario.json"), StandardCharsets.UTF_8));
        assertNotEquals("CHANGED", Files.readString(libraryRoot.resolve("base/world/overview.md"), StandardCharsets.UTF_8));
    }

    @Test
    void writePatchRevisionSnapshotsAndRestoreRoundTrip() throws Exception {
        String draftId = String.valueOf(svc.createDraft(Map.of("mode", "blank", "name", "Editable", "language", "en")).get("draftId"));
        String original = String.valueOf(svc.readFile(draftId, "world/overview.md").get("content"));
        Map<String, Object> w = svc.writeFile(draftId, "world/overview.md", "first version\n", "manual", "tester");
        assertEquals(1, w.get("revision"));
        Map<String, Object> p = svc.patchFile(draftId, "world/overview.md", "first", "second", false, "tester");
        assertEquals(2, p.get("revision"));
        assertEquals("second version\n", svc.readFile(draftId, "world/overview.md").get("content"));
        assertThrows(IllegalArgumentException.class,
                () -> svc.patchFile(draftId, "world/overview.md", "not-there", "x", false, "tester"));

        Map<String, Object> revs = svc.listRevisions(draftId);
        assertEquals(2, revs.get("currentRevision"));
        List<?> list = (List<?>) revs.get("revisions");
        assertEquals(3, list.size());

        svc.restoreRevision(draftId, 0);
        assertEquals(original, svc.readFile(draftId, "world/overview.md").get("content"));
        assertEquals(3, svc.readMeta(draftId).getRevision());
        assertEquals(4, ((List<?>) svc.listRevisions(draftId).get("revisions")).size());
    }

    @Test
    void pathSandboxRejectsTraversalHiddenAndUnsupportedFiles() throws Exception {
        String draftId = String.valueOf(svc.createDraft(Map.of("mode", "blank", "name", "Sandbox")).get("draftId"));
        for (String bad : List.of("../evil.json", "world/../../evil.json", ".draft.json", ".refs/x.json",
                ".agent/sessions/x.json", "/etc/passwd", "C:\\temp\\x.json", "world\\..\\evil.json")) {
            assertThrows(IllegalArgumentException.class, () -> svc.writeFile(draftId, bad, "x", "test", "tester"), bad);
            assertThrows(IllegalArgumentException.class, () -> svc.readFile(draftId, bad), bad);
        }
        assertThrows(IllegalArgumentException.class, () -> svc.writeFile(draftId, "evil.exe", "x", "test", "tester"));
        assertThrows(IllegalArgumentException.class, () -> svc.deleteFile(draftId, "scenario.json", "tester"));
        assertFalse(Files.exists(temp.resolve("evil.json")));
    }

    @Test
    void referencesStoredOutsidePublishAndSupportSearch() throws Exception {
        String draftId = String.valueOf(svc.createDraft(Map.of("mode", "blank", "name", "Refs")).get("draftId"));
        svc.addReference(draftId, "notes.md", "# Setting\nA city under eternal fog.\nThe clock tower never chimes.".getBytes(StandardCharsets.UTF_8));
        assertThrows(IllegalArgumentException.class, () -> svc.addReference(draftId, "image.png", new byte[]{1, 2, 3}));
        assertEquals(1, svc.listReferences(draftId).size());
        assertTrue(String.valueOf(svc.readReference(draftId, "notes.md").get("content")).contains("eternal fog"));
        assertTrue(svc.searchReferences(draftId, "clock").contains("clock tower"));
        assertFalse(svc.searchReferences(draftId, "clock").contains("eternal fog"));

        Map<String, Object> published = svc.publish(draftId, Map.of("name", "Refs Published", "keepDraft", true));
        assertTrue(Boolean.TRUE.equals(published.get("published")));
        assertEquals(false, published.get("draftDeleted"));
        assertEquals(true, published.get("keptDraft"));
        String newId = String.valueOf(published.get("id"));
        Path newDir = libraryRoot.resolve(newId);
        assertFalse(Files.exists(newDir.resolve(".refs")));
        assertFalse(Files.exists(newDir.resolve(".draft.json")));
        assertFalse(Files.exists(newDir.resolve(".revisions")));
        assertFalse(Files.exists(newDir.resolve(".agent")));
        assertTrue(Files.exists(newDir.resolve("scenario.json")));
        // 参考资料不随发布导出
        List<Path> visiblePublished;
        try (Stream<Path> s = Files.walk(newDir)) {
            visiblePublished = s.filter(Files::isRegularFile)
                    .filter(p -> !newDir.relativize(p).toString().replace('\\', '/').startsWith("."))
                    .toList();
        }
        assertTrue(visiblePublished.stream().noneMatch(p -> p.getFileName().toString().contains("notes")));
        assertTrue(svc.deleteReference(draftId, "notes.md"));
        assertTrue(svc.listReferences(draftId).isEmpty());
    }

    @Test
    void publishAlwaysCreatesNewIdAvoidsRuntimeCollisionsAndRequiresZeroErrors() throws Exception {
        String draftId = String.valueOf(svc.createDraft(Map.of("mode", "copy", "sourceId", "base", "name", "Publish Me")).get("draftId"));
        svc.addReference(draftId, "ref.txt", "reference text".getBytes(StandardCharsets.UTF_8));
        Files.createDirectories(paths.draftDir(draftId).resolve(".agent/sessions"));
        Files.writeString(paths.draftDir(draftId).resolve(".agent/sessions/x.json"), "{}", StandardCharsets.UTF_8);
        // 占用运行时目录，发布必须避开，防止新剧本继承无关运行时数据
        Files.createDirectories(runtimeRoot.resolve("s_tc1924/saves/current"));

        Map<String, Object> first = svc.publish(draftId, Map.of("name", "Published Alpha", "keepDraft", true));
        String id1 = String.valueOf(first.get("id"));
        assertNotEquals("s_tc1924", id1);
        assertTrue(id1.startsWith("s_tc1924-"));
        Path dir1 = libraryRoot.resolve(id1);
        assertTrue(Files.exists(dir1.resolve("scenario.json")));
        JsonNode manifest1 = om.readTree(dir1.resolve("scenario.json").toFile());
        assertEquals(id1, manifest1.path("scenarioId").asText());
        assertEquals("Published Alpha", manifest1.path("name").asText());
        assertFalse(Files.exists(dir1.resolve(".refs")));
        assertFalse(Files.exists(dir1.resolve(".revisions")));
        assertFalse(Files.exists(dir1.resolve(".agent")));
        assertFalse(Files.exists(dir1.resolve(".draft.json")));

        // 不覆盖 old scenario，也不覆盖 base
        Map<String, Object> second = svc.publish(draftId, Map.of("name", "Published Alpha", "keepDraft", true));
        String id2 = String.valueOf(second.get("id"));
        assertNotEquals(id1, id2);
        assertEquals("Published Alpha", om.readTree(libraryRoot.resolve(id1).resolve("scenario.json").toFile()).path("name").asText());
        assertNotEquals("Published Alpha", om.readTree(libraryRoot.resolve("base/scenario.json").toFile()).path("name").asText());

        // 校验门禁
        svc.writeFile(draftId, "scenario.json", "{}", "break", "test");
        ValidationResult broken = svc.validate(draftId);
        assertFalse(broken.isValid());
        IllegalArgumentException err = assertThrows(IllegalArgumentException.class, () -> svc.publish(draftId, Map.of()));
        assertTrue(err.getMessage().contains("Validation failed"));
    }

    @Test
    void scaffoldCreatesRegionsFactionsCharactersAndArcsWithSingleRevisionEach() throws Exception {
        String draftId = String.valueOf(svc.createDraft(Map.of("mode", "blank", "name", "Scaffold", "language", "en")).get("draftId"));
        Map<String, Object> region = svc.scaffold(draftId, Map.of("kind", "region", "name", "Harbor", "description", "Foggy docks.",
                "currency", "Harbor Crown", "commonKnowledge", "Fog rolls in every evening.\nDockers distrust outsiders."));
        String rid = String.valueOf(region.get("id"));
        assertTrue(rid.startsWith("r_"));
        assertEquals("world/regions/" + rid + ".json", region.get("openFile"));
        assertTrue(Files.exists(paths.draftDir(draftId).resolve("world/regions/" + rid + ".json")));
        assertTrue(Files.exists(paths.draftDir(draftId).resolve("world/regions/" + rid + ".md")));
        assertTrue(String.valueOf(svc.readFile(draftId, "world/regions/" + rid + ".md").get("content")).contains("Fog rolls in every evening."));
        Map<String, Object> childRegion = svc.scaffold(draftId, Map.of("kind", "region", "id", "r_old_town", "name", "Old Town",
                "parentId", rid, "description", "Historic quarter.", "commonKnowledge", "Old Town is inside the harbor district."));
        assertEquals("r_old_town", childRegion.get("id"));
        assertEquals("world/regions/r_old_town.json", childRegion.get("openFile"));
        JsonNode childEntry = om.readTree(paths.draftDir(draftId).resolve("world/regions/r_old_town.json").toFile());
        assertEquals("r_old_town", childEntry.path("id").asText());
        assertEquals(rid, childEntry.path("parentId").asText());
        assertThrows(IllegalArgumentException.class, () -> svc.scaffold(draftId, Map.of("kind", "region", "name", "Orphan", "parentId", "r_missing")));
        Map<String, Object> faction = svc.scaffold(draftId, Map.of("kind", "faction", "name", "Dock Guild", "description", "Controls the piers.",
                "commonKnowledge", "The guild controls all cargo permits."));
        String fid = String.valueOf(faction.get("id"));
        assertTrue(fid.startsWith("f_"));
        assertEquals("world/factions/" + fid + ".json", faction.get("openFile"));
        JsonNode factionEntry = om.readTree(paths.draftDir(draftId).resolve("world/factions/" + fid + ".json").toFile());
        assertEquals("Dock Guild", factionEntry.path("name").asText());
        assertEquals(1, factionEntry.path("commonKnowledge").size());
        assertTrue(Files.exists(paths.draftDir(draftId).resolve("world/factions/" + fid + ".md")));
        Map<String, Object> character = svc.scaffold(draftId, Map.of("kind", "character", "id", "c_maria", "name", "Maria", "role", "Dockmaster", "control", "AI", "description", "Sharp-eyed boss.",
                "secrets", "She skims cargo fees.\nShe hides her brother in the warehouse."));
        assertEquals("characters/c_maria/public.json", character.get("openFile"));
        assertTrue(Files.exists(paths.draftDir(draftId).resolve("characters/c_maria/public.json")));
        assertTrue(Files.exists(paths.draftDir(draftId).resolve("characters/c_maria/secret.json")));
        assertTrue(Files.exists(paths.draftDir(draftId).resolve("characters/c_maria/relations.jsonl")));
        JsonNode mariaSecret = om.readTree(paths.draftDir(draftId).resolve("characters/c_maria/secret.json").toFile());
        assertEquals(2, mariaSecret.path("data").path("secrets").size());
        assertEquals("She skims cargo fees.", mariaSecret.path("data").path("secrets").get(0).path("text").asText());
        assertTrue(mariaSecret.path("data").path("secrets").get(0).path("knownBy").toString().contains("c_maria"));
        JsonNode regionEntry = om.readTree(paths.draftDir(draftId).resolve("world/regions/" + rid + ".json").toFile());
        assertEquals("Harbor", regionEntry.path("name").asText());
        assertEquals("Harbor Crown", regionEntry.path("currency").asText());
        assertEquals(2, regionEntry.path("commonKnowledge").size());
        Map<String, Object> arc = svc.scaffold(draftId, Map.of("kind", "arc", "id", "a_dock", "name", "Dock Mystery", "arcKind", "MAIN", "setStartArc", true, "description", "A missing shipment."));
        assertEquals("arcs/a_dock/arc.json", arc.get("openFile"));
        assertTrue(Files.exists(paths.draftDir(draftId).resolve("arcs/a_dock/arc.json")));
        assertEquals("a_dock", om.readTree(paths.draftDir(draftId).resolve("scenario.json").toFile()).path("startArc").asText());
        JsonNode scaffoldWorld = om.readTree(paths.draftDir(draftId).resolve("world/world.json").toFile());
        // 拆分文件模式下实体不再写入 world.json 的 regions/factions 数组，但 docs 映射仍需登记
        assertFalse(scaffoldWorld.path("regions").toString().contains(rid));
        assertFalse(scaffoldWorld.path("factions").toString().contains(fid));
        assertEquals("world/regions/" + rid + ".md", scaffoldWorld.path("docs").path("regions").path(rid).asText());
        assertEquals("world/factions/" + fid + ".md", scaffoldWorld.path("docs").path("factions").path(fid).asText());
        ValidationResult validation = svc.validate(draftId);
        assertTrue(validation.isValid(), () -> "errors=" + validation.getErrors());
        // r0 + 5 次 scaffold（region + child region + faction + character + arc）
        assertEquals(5, svc.readMeta(draftId).getRevision());
        assertEquals(6, ((List<?>) svc.listRevisions(draftId).get("revisions")).size());

        // 重复 ID / 非法 ID 被拒绝
        assertThrows(IllegalArgumentException.class, () -> svc.scaffold(draftId, Map.of("kind", "region", "id", "c_maria", "name", "Dup")));
        assertThrows(IllegalArgumentException.class, () -> svc.scaffold(draftId, Map.of("kind", "character", "id", "bad-id!", "name", "Bad")));
    }

    @Test
    void blankSkeletonAndScaffoldUseLocalizedResources() throws Exception {
        String zh = String.valueOf(svc.createDraft(Map.of("mode", "blank", "name", "本地化", "language", "zh-CN")).get("draftId"));
        assertTrue(String.valueOf(svc.readFile(zh, "world/overview.md").get("content")).contains("# 世界总览"));
        Map<String, Object> zhRegion = svc.scaffold(zh, Map.of("kind", "region", "id", "r_harbor", "name", "港口",
                "description", "雾气弥漫的码头。", "commonKnowledge", "傍晚起雾。"));
        String zhDoc = String.valueOf(svc.readFile(zh, "world/regions/" + zhRegion.get("id") + ".md").get("content"));
        assertTrue(zhDoc.contains("# 地区：港口"));
        assertTrue(zhDoc.contains("## 常识"));
        svc.scaffold(zh, Map.of("kind", "arc", "id", "a_harbor", "name", "雾港谜案"));
        JsonNode zhArc = om.readTree(paths.draftDir(zh).resolve("arcs/a_harbor/arc.json").toFile());
        assertTrue(zhArc.path("nodes").get(0).path("scene").asText().contains("开场场景"));
        assertTrue(zhArc.path("nodes").get(0).path("options").get(0).path("text").asText().contains("交谈"));

        String en = String.valueOf(svc.createDraft(Map.of("mode", "blank", "name", "Localized", "language", "en")).get("draftId"));
        assertTrue(String.valueOf(svc.readFile(en, "world/overview.md").get("content")).contains("# World Overview"));
        Map<String, Object> enRegion = svc.scaffold(en, Map.of("kind", "region", "id", "r_harbor", "name", "Harbor",
                "description", "Foggy docks.", "commonKnowledge", "Fog rolls in every evening."));
        String enDoc = String.valueOf(svc.readFile(en, "world/regions/" + enRegion.get("id") + ".md").get("content"));
        assertTrue(enDoc.contains("# Region: Harbor"));
        assertTrue(enDoc.contains("## Common Knowledge"));
        svc.scaffold(en, Map.of("kind", "arc", "id", "a_harbor", "name", "Harbor Mystery"));
        JsonNode enArc = om.readTree(paths.draftDir(en).resolve("arcs/a_harbor/arc.json").toFile());
        assertTrue(enArc.path("nodes").get(0).path("scene").asText().contains("Opening scene"));
        assertTrue(enArc.path("nodes").get(0).path("options").get(0).path("text").asText().contains("Talk"));
    }

    @Test
    void splitWorldEntitiesMovesInlineEntriesAndItemScaffoldCreatesDoc() throws Exception {
        String draftId = String.valueOf(svc.createDraft(Map.of("mode", "blank", "name", "Split World", "language", "en")).get("draftId"));
        String worldJson = """
                {
                  "regions": [
                    {"id":"r_start","name":"Start","commonKnowledge":["A quiet starting town","People greet strangers"]},
                    {"id":"r_prov","name":"Province","commonKnowledge":["Province fact","Local rule"]},
                    {"id":"r_city","name":"City","parentId":"r_prov","commonKnowledge":["City fact","City rule"]}
                  ],
                  "factions": [
                    {"id":"f_guild","name":"Guild","commonKnowledge":["Guild controls trade","Guild meets on Fridays"]}
                  ],
                  "facts": [{"id":"fct_one","text":"A durable fact"}],
                  "docs": {"world":"world/overview.md","regions":{},"factions":{},"items":{}}
                }
                """;
        svc.writeFile(draftId, "world/world.json", worldJson, "inline world", "test");
        svc.writeFile(draftId, "world/regions/r_prov.md", "# Region: Province\n", "existing doc", "test");

        Map<String, Object> split = svc.splitWorldEntities(draftId);
        assertEquals(4, split.get("count"));
        List<?> moved = (List<?>) split.get("moved");
        assertTrue(moved.contains("world/regions/r_start.json"));
        assertTrue(moved.contains("world/regions/r_prov.json"));
        assertTrue(moved.contains("world/regions/r_city.json"));
        assertTrue(moved.contains("world/factions/f_guild.json"));
        JsonNode city = om.readTree(paths.draftDir(draftId).resolve("world/regions/r_city.json").toFile());
        assertEquals("r_prov", city.path("parentId").asText());
        JsonNode world = om.readTree(paths.draftDir(draftId).resolve("world/world.json").toFile());
        assertEquals(0, world.path("regions").size());
        assertEquals(0, world.path("factions").size());
        assertEquals("world/regions/r_prov.md", world.path("docs").path("regions").path("r_prov").asText());
        assertTrue(world.path("facts").toString().contains("fct_one"));
        ValidationResult afterSplit = svc.validate(draftId);
        assertTrue(afterSplit.isValid(), () -> "errors=" + afterSplit.getErrors());

        // 再次拆分应为空操作
        Map<String, Object> again = svc.splitWorldEntities(draftId);
        assertEquals(0, again.get("count"));

        // 物品文档快速新建：写入 world/items/<key>.md 并登记 docs.items
        Map<String, Object> item = svc.scaffold(draftId, Map.of("kind", "item", "id", "future_brief",
                "name", "Future Brief", "description", "A sealed dossier from the future."));
        assertEquals("item", item.get("kind"));
        assertEquals("future_brief", item.get("id"));
        assertEquals("world/items/future_brief.md", item.get("openFile"));
        assertTrue(Files.exists(paths.draftDir(draftId).resolve("world/items/future_brief.md")));
        assertTrue(String.valueOf(svc.readFile(draftId, "world/items/future_brief.md").get("content"))
                .contains("A sealed dossier from the future."));
        JsonNode worldAfterItem = om.readTree(paths.draftDir(draftId).resolve("world/world.json").toFile());
        assertEquals("world/items/future_brief.md", worldAfterItem.path("docs").path("items").path("future_brief").asText());
        ValidationResult afterItem = svc.validate(draftId);
        assertTrue(afterItem.isValid(), () -> "errors=" + afterItem.getErrors());

        assertThrows(IllegalArgumentException.class, () -> svc.scaffold(draftId, Map.of("kind", "item", "id", "future_brief", "name", "Duplicate")));
        assertThrows(IllegalArgumentException.class, () -> svc.scaffold(draftId, Map.of("kind", "item", "id", "bad-key!", "name", "Bad Key")));

        // 模板与提示词补充文件快速新建
        Map<String, Object> tpl = svc.scaffold(draftId, Map.of("kind", "template", "id", "t_witness", "name", "Witness",
                "description", "A local witness", "commonKnowledge", "People keep secrets\nLocals fear the police"));
        assertEquals("templates/t_witness.json", tpl.get("openFile"));
        JsonNode tplNode = om.readTree(paths.draftDir(draftId).resolve("templates/t_witness.json").toFile());
        assertEquals("t_witness", tplNode.path("id").asText());
        assertEquals(true, tplNode.path("data").path("transientBase").asBoolean());
        assertEquals(2, tplNode.path("data").path("commonKnowledge").size());
        Map<String, Object> prompt = svc.scaffold(draftId, Map.of("kind", "prompt", "id", "noir_style", "name", "Noir Style",
                "description", "Write in a terse noir style.", "promptStage", "narrative"));
        assertEquals("prompts/noir_style.txt", prompt.get("openFile"));
        assertTrue(String.valueOf(svc.readFile(draftId, "prompts/noir_style.txt").get("content")).contains("terse noir"));
        assertEquals("prompts/noir_style.txt",
                om.readTree(paths.draftDir(draftId).resolve("scenario.json").toFile()).path("promptExtras").path("narrative").asText());
        assertThrows(IllegalArgumentException.class, () -> svc.scaffold(draftId, Map.of("kind", "template", "id", "t_witness", "name", "Dup")));
        assertThrows(IllegalArgumentException.class, () -> svc.scaffold(draftId, Map.of("kind", "prompt", "id", "noir_style", "name", "Dup")));
        ValidationResult afterShortcuts = svc.validate(draftId);
        assertTrue(afterShortcuts.isValid(), () -> "errors=" + afterShortcuts.getErrors());
    }

    @Test
    @SuppressWarnings("unchecked")
    void revisionDiffReportsAddedModifiedAndDeletedFileChanges() throws Exception {
        String draftId = String.valueOf(svc.createDraft(Map.of("mode", "blank", "name", "Diff Test", "language", "en")).get("draftId"));
        svc.writeFile(draftId, "world/overview.md", "# World Overview\n\nOld line\n", "edit overview", "test");
        Map<String, Object> diff1 = svc.revisionDiff(draftId, 1);
        assertEquals(0, diff1.get("previousRevision"));
        List<Map<String, Object>> changes1 = (List<Map<String, Object>>) diff1.get("changes");
        Map<String, Object> overviewChange = changes1.stream().filter(c -> "world/overview.md".equals(c.get("path"))).findFirst().orElseThrow();
        assertEquals("modified", overviewChange.get("status"));
        assertTrue(((Number) overviewChange.get("additions")).intValue() >= 1);
        assertTrue(((Number) overviewChange.get("deletions")).intValue() >= 1);
        List<Map<String, Object>> lines = (List<Map<String, Object>>) overviewChange.get("lines");
        assertTrue(lines.stream().anyMatch(l -> "add".equals(l.get("type")) && "Old line".equals(l.get("text"))));
        assertTrue(lines.stream().anyMatch(l -> "del".equals(l.get("type"))
                && String.valueOf(l.get("text")).contains("Describe the core setting")));

        svc.writeFile(draftId, "notes/extra.md", "new note\n", "add note", "test");
        Map<String, Object> diff2 = svc.revisionDiff(draftId, 2);
        List<Map<String, Object>> changes2 = (List<Map<String, Object>>) diff2.get("changes");
        Map<String, Object> added = changes2.stream().filter(c -> "notes/extra.md".equals(c.get("path"))).findFirst().orElseThrow();
        assertEquals("added", added.get("status"));
        assertTrue(((List<Map<String, Object>>) added.get("lines")).stream()
                .anyMatch(l -> "add".equals(l.get("type")) && "new note".equals(l.get("text"))));

        // 跨修订累计差异（r1 → r2 只新增 notes/extra.md）
        Map<String, Object> range = svc.revisionRangeDiff(draftId, 1, 2);
        assertEquals(1, range.get("previousRevision"));
        assertEquals(2, range.get("revision"));
        List<Map<String, Object>> rangeChanges = (List<Map<String, Object>>) range.get("changes");
        assertEquals(1, rangeChanges.size());
        assertEquals("notes/extra.md", rangeChanges.get(0).get("path"));
        assertEquals("added", rangeChanges.get(0).get("status"));

        svc.deleteFile(draftId, "notes/extra.md", "test");
        Map<String, Object> diff3 = svc.revisionDiff(draftId, 3);
        List<Map<String, Object>> changes3 = (List<Map<String, Object>>) diff3.get("changes");
        Map<String, Object> deleted = changes3.stream().filter(c -> "notes/extra.md".equals(c.get("path"))).findFirst().orElseThrow();
        assertEquals("deleted", deleted.get("status"));
        assertThrows(IllegalArgumentException.class, () -> svc.revisionDiff(draftId, 999));
        assertThrows(IllegalArgumentException.class, () -> svc.revisionRangeDiff(draftId, 99, 1));
    }

    @Test
    void publishDeletesDraftByDefaultAndKeepsItWhenRequested() throws Exception {
        String draftId = String.valueOf(svc.createDraft(Map.of("mode", "blank", "name", "Publish Delete", "language", "en")).get("draftId"));
        Map<String, Object> published = svc.publish(draftId, Map.of());
        assertEquals(true, published.get("draftDeleted"));
        assertEquals(false, published.get("keptDraft"));
        assertFalse(Files.exists(paths.draftDir(draftId)));
        assertTrue(Files.isDirectory(libraryRoot.resolve(String.valueOf(published.get("id")))));
        assertTrue(svc.listDrafts().isEmpty());

        String keptId = String.valueOf(svc.createDraft(Map.of("mode", "blank", "name", "Publish Keep", "language", "en")).get("draftId"));
        Map<String, Object> kept = svc.publish(keptId, Map.of("keepDraft", true));
        assertEquals(false, kept.get("draftDeleted"));
        assertEquals(true, kept.get("keptDraft"));
        assertTrue(Files.exists(paths.draftDir(keptId).resolve(".draft.json")));
        assertEquals(1, svc.listDrafts().size());
    }

    @Test
    void deleteDraftRemovesDraftDirectory() throws Exception {
        String draftId = String.valueOf(svc.createDraft(Map.of("mode", "blank", "name", "To Delete")).get("draftId"));
        assertTrue(Files.exists(paths.draftDir(draftId)));
        svc.deleteDraft(draftId);
        assertFalse(Files.exists(paths.draftDir(draftId)));
        assertTrue(svc.listDrafts().isEmpty());
    }

    private static void copyTree(Path src, Path dst) throws Exception {
        try (Stream<Path> walk = Files.walk(src)) {
            for (Path p : walk.toList()) {
                Path target = dst.resolve(src.relativize(p));
                if (Files.isDirectory(p)) Files.createDirectories(target);
                else {
                    Files.createDirectories(target.getParent());
                    Files.copy(p, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }
}
