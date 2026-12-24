package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.scenario.ScenarioArchiveService;
import com.wanxiang.engine.service.scenario.ScenarioLibraryService;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import com.wanxiang.engine.service.scenario.ScenarioRuntimeService;
import com.wanxiang.engine.service.turn.TurnPipeline;
import com.wanxiang.engine.service.turn.TurnSnapshotService;
import com.wanxiang.engine.support.ScriptedLlm;
import com.wanxiang.engine.support.TestLlmConfig;
import com.wanxiang.engine.service.state.SaveStateData;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:wanxiang_portal_test;DB_CLOSE_DELAY=-1;NON_KEYWORDS=DAY,HOUR,MINUTE",
        "spring.jpa.hibernate.ddl-auto=validate",
        "wanxiang.llm.mock=true"
})
@Import(TestLlmConfig.class)
class ScenarioPortalIntegrationTest {

    private static Path tempRoot;
    private static Path libraryRoot;
    private static Path runtimeRoot;

    @DynamicPropertySource
    static void dirs(DynamicPropertyRegistry registry) throws Exception {
        tempRoot = Files.createTempDirectory("wanxiang-portal-test-");
        libraryRoot = tempRoot.resolve("scenarios");
        runtimeRoot = tempRoot.resolve("runtime");
        copyTree(Paths.get("scenarios/timecop_1924"), libraryRoot.resolve("alpha"));
        copyTree(Paths.get("scenarios/timecop_1924"), libraryRoot.resolve("beta"));
        rewriteManifest(libraryRoot.resolve("alpha"), "s_alpha", "Alpha Scenario");
        rewriteManifest(libraryRoot.resolve("beta"), "s_beta", "Beta Scenario");
        registry.add("wanxiang.scenarios-dir", () -> libraryRoot.toString());
        registry.add("wanxiang.runtime-dir", () -> runtimeRoot.toString());
        registry.add("wanxiang.scenario-dir", () -> libraryRoot.resolve("alpha").toString());
    }

    private static void rewriteManifest(Path dir, String scenarioId, String name) throws Exception {
        ObjectMapper om = new ObjectMapper();
        ObjectNode man = (ObjectNode) om.readTree(dir.resolve("scenario.json").toFile());
        man.put("scenarioId", scenarioId);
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

    @Autowired ScenarioLibraryService libraryService;
    @Autowired ScenarioRuntimeService runtimeService;
    @Autowired ScenarioArchiveService archiveService;
    @Autowired ScenarioRuntimePaths runtimePaths;
    @Autowired TurnPipeline pipeline;
    @Autowired TurnSnapshotService snapshotService;
    @Autowired ScriptedLlm scriptedLlm;
    @Autowired SaveStateStore saveRepo;
    @Autowired ActorStore actorRepo;
    @Autowired ObjectMapper om;

    private SaveState save() {
        return saveRepo.find(TurnPipeline.SLOT).orElseThrow();
    }

    private String factJson(String playerId, String playerName, String marker) throws Exception {
        Map<String, Object> fact = new LinkedHashMap<>();
        fact.put("actor", playerId);
        fact.put("name", playerName);
        fact.put("did", "acted for " + marker);
        fact.put("result", "done " + marker);
        fact.put("visible", "full");
        fact.put("perceived_by", List.of(playerId));
        Map<String, Object> deltas = new LinkedHashMap<>();
        deltas.put("time", "+10m");
        deltas.put("new_facts", List.of(marker));
        deltas.put("newEvents", List.of(Map.of("summary", "event " + marker, "witnessed_by", List.of(playerId))));
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("facts", List.of(fact));
        root.put("deltas", deltas);
        return om.writeValueAsString(root);
    }

    private String narrativeJson(String text) throws Exception {
        return om.writeValueAsString(Map.of("narration", text, "options", List.of(
                Map.of("kind", "push", "text", "Push forward"),
                Map.of("kind", "investigate", "text", "Observe carefully"),
                Map.of("kind", "talk", "text", "Talk to someone"),
                Map.of("kind", "risk", "text", "Take a risk"))));
    }

    private void playOneTurn(String input, String marker) throws Exception {
        SaveState before = save();
        String playerId = before.getPlayerId();
        String playerName = actorRepo.findById(playerId).map(Actor::getName).orElse(playerId);
        scriptedLlm.reset();
        scriptedLlm.enqueue(
                factJson(playerId, playerName, marker),
                narrativeJson("Narration for " + marker),
                "{\"time\":\"+10m\"}",
                "{\"pass\":true}");
        Map<String, Object> res = pipeline.run(input);
        assertEquals(1, ((Number) res.get("turnNo")).intValue());
        assertEquals(5, scriptedLlm.calls(), "无角色 Agent 介入时应只调用事实/叙事/记录/双审校小组");
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> item(List<Map<String, Object>> list, String id) {
        return list.stream().filter(m -> id.equals(m.get("id"))).findFirst().orElseThrow();
    }

    @Test
    void portalSwitchPreservesPerScenarioProgressAndRuntimeIsolation() throws Exception {
        // 初始状态：两个剧本都在门户里，alpha 是启动默认活动剧本
        List<Map<String, Object>> initial = libraryService.list();
        assertEquals(List.of("alpha", "beta"), initial.stream().map(m -> m.get("id")).toList());
        Map<String, Object> alphaItem = item(initial, "alpha");
        Map<String, Object> betaItem = item(initial, "beta");
        assertEquals("Alpha Scenario", alphaItem.get("name"));
        assertEquals("Beta Scenario", betaItem.get("name"));
        assertEquals(true, alphaItem.get("active"));
        assertEquals(false, betaItem.get("active"));
        assertTrue(((Number) alphaItem.get("characters")).intValue() > 0);
        assertTrue(((Number) alphaItem.get("nodes")).intValue() > 0);
        assertFalse(alphaItem.containsKey("secrets"));
        assertEquals(false, betaItem.get("hasSave"));

        // alpha 游玩 1 回合
        playOneTurn("alpha action", "ALPHA_MARKER_FACT");
        assertTrue(SaveStateData.of(save()).facts().contains("ALPHA_MARKER_FACT"));
        Path alphaDir = runtimePaths.perScenarioDir("alpha");
        Files.writeString(runtimePaths.secretsDir().resolve("scenario-marker.txt"), "ALPHA_SECRET_FILE", StandardCharsets.UTF_8);
        assertTrue(Files.exists(alphaDir.resolve("audit/prompts/turn-0001.txt")));
        assertTrue(Files.isDirectory(alphaDir.resolve("snapshots/turn-0001")));
        assertTrue(snapshotService.info().get("snapshots").toString().contains("1"));

        // 切入 beta：alpha 进度被保存，beta 新开局为 turn0
        Map<String, Object> openedBeta = runtimeService.openScenario("beta");
        assertEquals("beta", openedBeta.get("id"));
        assertEquals(true, openedBeta.get("fresh"));
        assertEquals("beta", runtimePaths.activeScenarioId());
        SaveState beta0 = save();
        assertEquals(0, SaveStateData.of(beta0).turnNo());
        assertEquals("Beta Scenario", beta0.getData().get("scenarioName"));
        assertFalse(SaveStateData.of(beta0).facts().contains("ALPHA_MARKER_FACT"));
        Path betaDir = runtimePaths.perScenarioDir("beta");
        assertTrue(Files.exists(betaDir.resolve("snapshots/turn-0000")));
        assertFalse(Files.exists(betaDir.resolve("secrets/scenario-marker.txt")));
        assertFalse(Files.exists(betaDir.resolve("audit/prompts/turn-0001.txt")));
        // alpha 的存档包已更新为第 1 回合
        Path alphaSaveMeta = alphaDir.resolve("saves/current/meta.json");
        assertTrue(Files.exists(alphaSaveMeta));
        assertEquals(1, om.readTree(alphaSaveMeta.toFile()).path("turnNo").asInt());
        // beta 的 turn0 存档包也已生成
        assertTrue(Files.exists(betaDir.resolve("saves/current/meta.json")));
        var betaMeta = om.readTree(betaDir.resolve("saves/current/meta.json").toFile());
        assertEquals(0, betaMeta.path("turnNo").asInt());
        assertEquals(TurnSnapshotService.SNAPSHOT_SCHEMA_VERSION, betaMeta.path("schemaVersion").asInt(),
                "快照 meta.json 应写入显式 schemaVersion");

        // beta 游玩 1 回合
        playOneTurn("beta action", "BETA_MARKER_FACT");
        assertTrue(SaveStateData.of(save()).facts().contains("BETA_MARKER_FACT"));
        assertFalse(SaveStateData.of(save()).facts().contains("ALPHA_MARKER_FACT"));
        Files.writeString(runtimePaths.secretsDir().resolve("scenario-marker.txt"), "BETA_SECRET_FILE", StandardCharsets.UTF_8);
        assertTrue(Files.exists(betaDir.resolve("audit/prompts/turn-0001.txt")));
        assertTrue(Files.readString(betaDir.resolve("audit/prompts/turn-0001.txt")).contains("beta action"));
        // alpha 的审计/秘密文件未被 beta 覆盖
        assertTrue(Files.readString(alphaDir.resolve("audit/prompts/turn-0001.txt")).contains("alpha action"));
        assertEquals("ALPHA_SECRET_FILE", Files.readString(alphaDir.resolve("secrets/scenario-marker.txt")));
        assertEquals("BETA_SECRET_FILE", Files.readString(betaDir.resolve("secrets/scenario-marker.txt")));

        // 门户列表：alpha 非活动但保存第 1 回合，beta 活动第 1 回合
        List<Map<String, Object>> afterBeta = libraryService.list();
        Map<String, Object> alphaListed = item(afterBeta, "alpha");
        Map<String, Object> betaListed = item(afterBeta, "beta");
        assertEquals(false, alphaListed.get("active"));
        assertEquals(true, betaListed.get("active"));
        assertEquals(1, ((Map<?, ?>) alphaListed.get("save")).get("turnNo"));
        assertEquals(1, ((Map<?, ?>) betaListed.get("save")).get("turnNo"));
        assertEquals(true, alphaListed.get("started"));
        assertEquals(true, betaListed.get("started"));

        // 切回 alpha：恢复第 1 回合的事实/存档/审计/秘密文件
        Map<String, Object> openedAlpha = runtimeService.openScenario("alpha");
        assertEquals("alpha", openedAlpha.get("id"));
        assertEquals(true, openedAlpha.get("restored"));
        assertEquals("alpha", runtimePaths.activeScenarioId());
        SaveState alpha1 = save();
        assertEquals(1, SaveStateData.of(alpha1).turnNo());
        assertEquals("Alpha Scenario", alpha1.getData().get("scenarioName"));
        assertTrue(SaveStateData.of(alpha1).facts().contains("ALPHA_MARKER_FACT"));
        assertFalse(SaveStateData.of(alpha1).facts().contains("BETA_MARKER_FACT"));
        assertTrue(Files.readString(alphaDir.resolve("audit/prompts/turn-0001.txt")).contains("alpha action"));
        assertFalse(Files.exists(alphaDir.resolve("audit/prompts/turn-0002.txt")));
        assertEquals("ALPHA_SECRET_FILE", Files.readString(alphaDir.resolve("secrets/scenario-marker.txt")));
        assertEquals("BETA_SECRET_FILE", Files.readString(betaDir.resolve("secrets/scenario-marker.txt")));
        assertEquals(1, ((Number) snapshotService.info().get("currentTurn")).intValue());
        assertEquals(1, ((Number) snapshotService.info().get("availableSteps")).intValue());
        // beta 存档包保留第 1 回合
        assertEquals(1, om.readTree(betaDir.resolve("saves/current/meta.json").toFile()).path("turnNo").asInt());
        assertTrue(Files.exists(betaDir.resolve("saves/current/save_state.json")));

        // 再次点击当前剧本：不重新加载，保持进度
        Map<String, Object> again = runtimeService.openScenario("alpha");
        assertEquals(true, again.get("noop"));
        assertEquals(1, SaveStateData.of(save()).turnNo());

        // 打开不存在/非法剧本：报错且不破坏当前活动剧本
        assertThrows(IllegalArgumentException.class, () -> runtimeService.openScenario("no_such_scenario"));
        assertThrows(IllegalArgumentException.class, () -> runtimeService.openScenario("../alpha"));
        assertEquals("alpha", runtimePaths.activeScenarioId());
        assertEquals(1, SaveStateData.of(save()).turnNo());
        assertTrue(SaveStateData.of(save()).facts().contains("ALPHA_MARKER_FACT"));

        // 非破坏性导入 zip：加入剧本库但不切换、不影响存档；重复导入自动改名
        byte[] zip = archiveService.exportZip("beta");
        Map<String, Object> imp1 = archiveService.importAsNew(zip);
        Map<String, Object> imp2 = archiveService.importAsNew(zip);
        String importId1 = String.valueOf(imp1.get("id"));
        String importId2 = String.valueOf(imp2.get("id"));
        assertNotEquals(importId1, importId2);
        assertNotEquals("beta", importId1);
        assertEquals(true, imp1.get("imported"));
        assertEquals("alpha", runtimePaths.activeScenarioId());
        assertEquals(1, SaveStateData.of(save()).turnNo());
        assertTrue(libraryService.list().stream().anyMatch(m -> importId1.equals(m.get("id"))));
        assertTrue(libraryService.list().stream().anyMatch(m -> importId2.equals(m.get("id"))));
        assertFalse(Files.exists(runtimePaths.perScenarioDir(importId1).resolve("saves/current/save_state.json")));

        // 打开新导入剧本：新开局 turn0；再切回 alpha 仍恢复第 1 回合
        Map<String, Object> openedImport = runtimeService.openScenario(importId1);
        assertEquals(true, openedImport.get("fresh"));
        assertEquals(0, SaveStateData.of(save()).turnNo());
        assertEquals("Beta Scenario", save().getData().get("scenarioName"));
        Map<String, Object> backAlpha = runtimeService.openScenario("alpha");
        assertEquals(true, backAlpha.get("restored"));
        assertEquals(1, SaveStateData.of(save()).turnNo());
        assertTrue(SaveStateData.of(save()).facts().contains("ALPHA_MARKER_FACT"));

        // 删除非活动剧本：静态目录与独立运行时目录一并移除，不影响当前活动剧本
        assertThrows(IllegalArgumentException.class, () -> archiveService.deleteScenario("alpha"));
        assertThrows(IllegalArgumentException.class, () -> archiveService.deleteScenario("no_such_scenario"));
        assertThrows(IllegalArgumentException.class, () -> archiveService.deleteScenario("../alpha"));
        Map<String, Object> deleted = archiveService.deleteScenario("beta");
        assertEquals(true, deleted.get("deleted"));
        assertEquals("beta", deleted.get("id"));
        assertEquals("Beta Scenario", deleted.get("scenario"));
        assertTrue(libraryService.list().stream().noneMatch(m -> "beta".equals(m.get("id"))));
        assertFalse(Files.exists(libraryRoot.resolve("beta")));
        assertFalse(Files.exists(runtimePaths.perScenarioDir("beta")));
        assertEquals("alpha", runtimePaths.activeScenarioId());
        assertEquals(1, SaveStateData.of(save()).turnNo());
        assertThrows(IllegalArgumentException.class, () -> archiveService.deleteScenario("beta"));
    }
}
