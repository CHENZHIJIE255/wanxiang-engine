package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.domain.content.TextBlock;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.store.ArcStore;
import com.wanxiang.engine.service.store.BeliefStore;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.store.ScenarioContentStore;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import com.wanxiang.engine.service.scenario.ScenarioRuntimeService;
import com.wanxiang.engine.service.turn.TurnPipeline;
import com.wanxiang.engine.service.state.SaveStateData;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:wanxiang_sync_test;DB_CLOSE_DELAY=-1;NON_KEYWORDS=DAY,HOUR,MINUTE",
        "spring.jpa.hibernate.ddl-auto=validate",
        "wanxiang.llm.mock=true"
})
class ScenarioStaticSyncIntegrationTest {

    private static Path tempRoot;
    private static Path libraryRoot;

    @DynamicPropertySource
    static void dirs(DynamicPropertyRegistry registry) throws Exception {
        tempRoot = Files.createTempDirectory("wanxiang-sync-test-");
        libraryRoot = tempRoot.resolve("scenarios");
        copyTree(Paths.get("scenarios/timecop_1924"), libraryRoot.resolve("alpha"));
        copyTree(Paths.get("scenarios/timecop_1924"), libraryRoot.resolve("beta"));
        rewriteManifest(libraryRoot.resolve("alpha"), "Alpha Scenario");
        rewriteManifest(libraryRoot.resolve("beta"), "Beta Scenario");
        registry.add("wanxiang.scenarios-dir", () -> libraryRoot.toString());
        registry.add("wanxiang.runtime-dir", () -> tempRoot.resolve("runtime").toString());
        registry.add("wanxiang.scenario-dir", () -> libraryRoot.resolve("alpha").toString());
    }

    private static void rewriteManifest(Path dir, String name) throws Exception {
        ObjectMapper om = new ObjectMapper();
        ObjectNode man = (ObjectNode) om.readTree(dir.resolve("scenario.json").toFile());
        man.put("name", name);
        om.writerWithDefaultPrettyPrinter().writeValue(dir.resolve("scenario.json").toFile(), man);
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

    @Autowired ScenarioRuntimeService runtimeService;
    @Autowired ScenarioRuntimePaths runtimePaths;
    @Autowired SaveStateStore saveRepo;
    @Autowired ActorStore actorRepo;
    @Autowired ScenarioContentStore contentStore;
    @Autowired ArcStore arcStore;
    @Autowired BeliefStore beliefRepo;
    @Autowired ObjectMapper om;

    private SaveState save() {
        return saveRepo.find(TurnPipeline.SLOT).orElseThrow();
    }

    @Test
    void switchingBackReappliesLatestScenarioStaticDataWhilePreservingRuntimeState() throws Exception {
        SaveState st = save();
        String playerId = st.getPlayerId();
        assertTrue(((List<?>) st.getData().get("inventory")).stream()
                .anyMatch(m -> m instanceof Map<?, ?> mm && "时空锚定腕表".equals(mm.get("name"))), "开局物品栏应从主角 secret.json items 初始化");
        assertTrue(st.getData().get("initialInventory") instanceof List<?>, "应保存重置用的 initialInventory 基线");
        st.getData().put("turnNo", 3);
        st.getData().put("runtimeMarker", "KEEP_RUNTIME");
        saveRepo.save(st);
        Actor player = actorRepo.findById(playerId).orElseThrow();
        player.getData().put("runtimeMarker", "KEEP_ACTOR_RUNTIME");
        actorRepo.save(player);

        Path alpha = libraryRoot.resolve("alpha");

        // ---- 模板：删除一个、更新一个、新增一个 ----
        Path tplDir = alpha.resolve("templates");
        List<Path> tplFiles;
        try (Stream<Path> s = Files.list(tplDir)) {
            tplFiles = s.filter(p -> p.toString().endsWith(".json")).sorted().toList();
        }
        Path defaultTpl = null, removeTpl = null;
        ObjectNode defaultTplJson = null;
        for (Path f : tplFiles) {
            ObjectNode t = (ObjectNode) om.readTree(f.toFile());
            if (t.path("data").path("default").asBoolean(false)) {
                defaultTpl = f;
                defaultTplJson = t;
            } else if (removeTpl == null) {
                removeTpl = f;
            }
        }
        assertNotNull(defaultTpl);
        assertNotNull(removeTpl);
        String removedTemplateId = om.readTree(removeTpl.toFile()).path("id").asText();
        String updatedTemplateId = defaultTplJson.path("id").asText();
        Files.delete(removeTpl);
        defaultTplJson.withObject("/data").put("description", "UPDATED_TEMPLATE_DESC");
        om.writerWithDefaultPrettyPrinter().writeValue(defaultTpl.toFile(), defaultTplJson);
        Files.writeString(tplDir.resolve("passerby_french.json"), """
                {"id":"t_sync_fr","name":"French Passerby","data":{"transientBase":true,"tags":["法国","法国人"],"speech":"bonjour"}}
                """, StandardCharsets.UTF_8);

        // ---- 世界：地区/事实/文档 更新、删除、新增 ----
        Path worldFile = alpha.resolve("world/world.json");
        ObjectNode world = (ObjectNode) om.readTree(worldFile.toFile());
        Path regionsDir = alpha.resolve("world/regions");
        List<Path> regionFiles;
        try (Stream<Path> s = Files.list(regionsDir)) {
            regionFiles = s.filter(p -> p.toString().endsWith(".json")).sorted().toList();
        }
        assertTrue(regionFiles.size() >= 2);
        Path updatedRegionFile = regionFiles.get(0);
        ObjectNode updatedRegion = (ObjectNode) om.readTree(updatedRegionFile.toFile());
        String updatedRegionId = updatedRegion.path("id").asText();
        updatedRegion.put("name", "Updated Region Name");
        om.writerWithDefaultPrettyPrinter().writeValue(updatedRegionFile.toFile(), updatedRegion);
        Path removedRegionFile = regionFiles.get(1);
        String removedRegionId = om.readTree(removedRegionFile.toFile()).path("id").asText();
        Files.delete(removedRegionFile);
        Files.writeString(regionsDir.resolve("r_syncnew.json"), """
                {"id":"r_syncnew","name":"Sync New Region","commonKnowledge":["A newly added region fact"]}
                """, StandardCharsets.UTF_8);
        ((ObjectNode) world.with("docs").with("regions")).remove(removedRegionId);
        ((ObjectNode) world.with("docs").with("regions")).put("r_syncnew", "world/regions/sync_new.md");
        Files.writeString(alpha.resolve("world/regions/sync_new.md"), "# Sync New Region\n\nNEW_DOC_CONTENT\n", StandardCharsets.UTF_8);
        String removedItemKey = world.with("docs").with("items").fieldNames().next();
        ((ObjectNode) world.with("docs").with("items")).remove(removedItemKey);

        ArrayNode facts = (ArrayNode) world.withArray("facts");
        String removedFactId = facts.get(0).path("id").asText();
        facts.remove(0);
        String updatedFactId = facts.get(0).path("id").asText();
        ((ObjectNode) facts.get(0)).put("text", "UPDATED_FACT_TEXT");
        ObjectNode newFact = facts.addObject();
        newFact.put("id", "f_syncnew");
        newFact.put("text", "NEW_SYNC_FACT");
        om.writerWithDefaultPrettyPrinter().writeValue(worldFile.toFile(), world);

        // ---- 角色：更新一个 AI 角色、删除一个 AI 角色、新增一个角色 ----
        Path charsDir = alpha.resolve("characters");
        List<Path> charDirs;
        try (Stream<Path> s = Files.list(charsDir)) {
            charDirs = s.filter(Files::isDirectory).sorted().toList();
        }
        Path updateCharDir = null, removeCharDir = null;
        for (Path d : charDirs) {
            Path pub = d.resolve("public.json");
            if (!Files.isRegularFile(pub)) continue;
            JsonNode pj = om.readTree(pub.toFile());
            String id = pj.path("id").asText();
            if (id.equals(playerId)) continue;
            if ("AI".equals(pj.path("control").asText())) {
                if (updateCharDir == null) updateCharDir = d;
                else if (removeCharDir == null) removeCharDir = d;
            }
        }
        assertNotNull(updateCharDir);
        assertNotNull(removeCharDir);
        String updatedCharId = om.readTree(updateCharDir.resolve("public.json").toFile()).path("id").asText();
        String removedCharId = om.readTree(removeCharDir.resolve("public.json").toFile()).path("id").asText();
        ObjectNode updatePub = (ObjectNode) om.readTree(updateCharDir.resolve("public.json").toFile());
        ((ObjectNode) updatePub.with("data")).put("role", "UPDATED_ROLE");
        om.writerWithDefaultPrettyPrinter().writeValue(updateCharDir.resolve("public.json").toFile(), updatePub);
        ObjectNode updateSec = (ObjectNode) om.readTree(updateCharDir.resolve("secret.json").toFile());
        ((ObjectNode) updateSec.with("data")).put("persona", "UPDATED_PERSONA");
        om.writerWithDefaultPrettyPrinter().writeValue(updateCharDir.resolve("secret.json").toFile(), updateSec);

        // 删除角色目录（同时清理对它的引用，保持数据自洽）
        deleteTree(removeCharDir);

        Path newCharDir = charsDir.resolve("c_syncnew");
        Files.createDirectories(newCharDir);
        Files.writeString(newCharDir.resolve("public.json"), """
                {"id":"c_syncnew","name":"Sync Newcomer","publicName":"Newcomer","kind":"INDIVIDUAL","control":"AI","templates":[],"data":{"role":"newcomer","aliases":[],"known":true}}
                """, StandardCharsets.UTF_8);
        Files.writeString(newCharDir.resolve("secret.json"), """
                {"id":"c_syncnew","trueName":"Sync Newcomer","trueIdentity":"tester","data":{"persona":"NEW_PERSONA","examples":"","secrets":[],"stats":{"hp":100},"items":[{"id":"item_sync","name":"Sync Item","worldItem":"future_brief"}],"motives":{"current":{"text":"sync motive","weight":50,"urgency":70}},"agenda":{"title":"sync agenda","hoursPerStep":1.5,"steps":["step one"]}},"beliefs":[{"text":"FALSIFIABLE_FALSE","layer":"CURRENT","certainty":0.6,"truthValue":"UNKNOWN","falsifiable":false}]}
                """, StandardCharsets.UTF_8);
        Files.writeString(newCharDir.resolve("relations.jsonl"), "", StandardCharsets.UTF_8);

        // ---- 支线：更新场景/标题，新增节点，新增/删除线索，保留线索已解锁状态 ----
        Path arcDir;
        try (Stream<Path> s = Files.list(alpha.resolve("arcs"))) {
            arcDir = s.filter(Files::isDirectory).findFirst().orElseThrow();
        }
        ObjectNode arc = (ObjectNode) om.readTree(arcDir.resolve("arc.json").toFile());
        arc.put("title", "UPDATED_ARC_TITLE");
        ArrayNode nodes = (ArrayNode) arc.withArray("nodes");
        String firstNodeId = nodes.get(0).path("id").asText();
        ((ObjectNode) nodes.get(0)).put("scene", "UPDATED_SCENE");
        ObjectNode newNode = nodes.addObject();
        newNode.put("id", "n_syncnew");
        newNode.put("ord", nodes.size());
        newNode.put("scene", "SYNC_NEW_NODE_SCENE");
        ArrayNode newOpts = newNode.putArray("options");
        newOpts.addObject().put("kind", "talk").put("text", "SYNC_OPTION");
        ArrayNode clues = (ArrayNode) arc.withArray("clues");
        String removedClueId = clues.get(clues.size() - 1).path("id").asText();
        clues.remove(clues.size() - 1);
        String existingClueId = clues.get(0).path("id").asText();
        ObjectNode newClue = clues.addObject();
        newClue.put("id", "cl_syncnew");
        newClue.put("nodeId", firstNodeId);
        newClue.put("content", "SYNC_NEW_CLUE");
        om.writerWithDefaultPrettyPrinter().writeValue(arcDir.resolve("arc.json").toFile(), arc);

        var existingClue = arcStore.findClueById(existingClueId).orElseThrow();
        existingClue.setUnlocked(true);
        arcStore.saveClue(existingClue);

        // 切到 beta（保存 alpha 旧存档包），再切回 alpha（旧存档包恢复 → 用最新静态文件覆盖）
        runtimeService.openScenario("beta");
        var opened = runtimeService.openScenario("alpha");
        assertEquals(true, opened.get("restored"));

        // 运行时状态保留
        SaveState after = save();
        assertEquals(3, SaveStateData.of(after).turnNo());
        assertEquals("KEEP_RUNTIME", after.getData().get("runtimeMarker"));
        assertEquals("alpha", after.getData().get("scenarioKey"));
        Actor playerAfter = actorRepo.findById(playerId).orElseThrow();
        assertEquals("KEEP_ACTOR_RUNTIME", playerAfter.getData().get("runtimeMarker"));

        // 模板：删除旧文件 → 数据库删除；更新/新增生效
        assertTrue(contentStore.findTemplateById(removedTemplateId).isEmpty(), "删除模板文件后应从数据库移除");
        assertTrue(contentStore.findTemplateById("t_sync_fr").isPresent(), "新增模板应导入数据库");
        assertEquals("UPDATED_TEMPLATE_DESC", contentStore.findTemplateById(updatedTemplateId).orElseThrow().getData().get("description"));

        // 世界事实/地区/文档
        assertTrue(contentStore.findWorldFactById(removedFactId).isEmpty());
        assertEquals("UPDATED_FACT_TEXT", contentStore.findWorldFactById(updatedFactId).orElseThrow().getText());
        assertEquals("NEW_SYNC_FACT", contentStore.findWorldFactById("f_syncnew").orElseThrow().getText());
        assertEquals("Updated Region Name", actorRepo.findById(updatedRegionId).orElseThrow().getName());
        assertTrue(actorRepo.findById(removedRegionId).isEmpty());
        assertTrue(actorRepo.findById("r_syncnew").isPresent());
        assertTrue(contentStore.findTextBlockByOwnerIdAndField("r_syncnew", "lore").orElseThrow().getContent().contains("NEW_DOC_CONTENT"));
        assertTrue(contentStore.findTextBlockByOwnerIdAndField("i_" + removedItemKey, "lore").isEmpty(), "删除文档映射后旧文档应清除");

        // 角色：更新、新增、删除
        Actor updated = actorRepo.findById(updatedCharId).orElseThrow();
        assertEquals("UPDATED_ROLE", updated.getData().get("role"));
        assertEquals("UPDATED_PERSONA", contentStore.findTextBlockByOwnerIdAndField(updatedCharId, "persona").orElseThrow().getContent());
        Actor syncNew = actorRepo.findById("c_syncnew").orElseThrow();
        assertEquals("NEW_PERSONA", contentStore.findTextBlockByOwnerIdAndField("c_syncnew", "persona").orElseThrow().getContent());
        assertEquals(false, beliefRepo.findByHolderId("c_syncnew").stream()
                .filter(b -> "FALSIFIABLE_FALSE".equals(b.getText())).findFirst().orElseThrow().isFalsifiable(),
                "beliefs[].falsifiable=false 必须被加载保留");
        assertTrue(syncNew.getData().get("motives") instanceof Map<?, ?>);
        assertTrue(syncNew.getData().get("agenda") instanceof Map<?, ?>);
        assertTrue(syncNew.getData().get("items") instanceof List<?>);
        assertTrue(actorRepo.findById(removedCharId).isEmpty(), "已移除的固定角色应从数据库删除");
        assertTrue(beliefRepo.findByHolderId(removedCharId).isEmpty(), "被移除角色的运行时信念/孤儿记录应清理");

        // 支线：节点/线索/标题更新，运行时解锁状态保留
        assertEquals("UPDATED_ARC_TITLE", arcStore.findArcById(arc.path("id").asText()).orElseThrow().getTitle());
        assertEquals("UPDATED_SCENE", arcStore.findNodeById(firstNodeId).orElseThrow().getScene());
        assertTrue(arcStore.findNodeById("n_syncnew").isPresent());
        assertTrue(arcStore.findClueById("cl_syncnew").isPresent());
        assertFalse(arcStore.findClueById("cl_syncnew").orElseThrow().isUnlocked());
        assertTrue(arcStore.findClueById(removedClueId).isEmpty());
        assertTrue(arcStore.findClueById(existingClueId).orElseThrow().isUnlocked(), "已解锁线索的运行时状态应保留");
    }

    private static void deleteTree(Path path) throws Exception {
        try (Stream<Path> walk = Files.walk(path)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try { Files.deleteIfExists(p); } catch (Exception ignored) { }
            });
        }
    }
}
