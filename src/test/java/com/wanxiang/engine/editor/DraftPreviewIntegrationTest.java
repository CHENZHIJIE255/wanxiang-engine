package com.wanxiang.engine.editor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wanxiang.engine.editor.draft.DraftPreviewService;
import com.wanxiang.engine.editor.draft.DraftService;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.scenario.ScenarioArchiveService;
import com.wanxiang.engine.service.scenario.ScenarioLibraryService;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import com.wanxiang.engine.service.scenario.ScenarioRuntimeService;
import com.wanxiang.engine.service.turn.TurnPipeline;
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
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:wanxiang_editor_test;DB_CLOSE_DELAY=-1;NON_KEYWORDS=DAY,HOUR,MINUTE",
        "spring.jpa.hibernate.ddl-auto=validate",
        "wanxiang.llm.mock=true"
})
class DraftPreviewIntegrationTest {

    private static Path tempRoot;
    private static Path libraryRoot;
    private static Path runtimeRoot;

    @DynamicPropertySource
    static void dirs(DynamicPropertyRegistry registry) throws Exception {
        tempRoot = Files.createTempDirectory("wanxiang-editor-test-");
        libraryRoot = tempRoot.resolve("scenarios");
        runtimeRoot = tempRoot.resolve("runtime");
        copyTree(Paths.get("scenarios/timecop_1924"), libraryRoot.resolve("alpha"));
        ObjectMapper om = new ObjectMapper();
        ObjectNode man = (ObjectNode) om.readTree(libraryRoot.resolve("alpha/scenario.json").toFile());
        man.put("scenarioId", "s_alpha");
        man.put("name", "Alpha Scenario");
        om.writerWithDefaultPrettyPrinter().writeValue(libraryRoot.resolve("alpha/scenario.json").toFile(), man);
        registry.add("wanxiang.scenarios-dir", () -> libraryRoot.toString());
        registry.add("wanxiang.runtime-dir", () -> runtimeRoot.toString());
        registry.add("wanxiang.scenario-dir", () -> libraryRoot.resolve("alpha").toString());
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

    @Autowired DraftService draftService;
    @Autowired DraftPreviewService previewService;
    @Autowired ScenarioRuntimeService runtimeService;
    @Autowired ScenarioLibraryService libraryService;
    @Autowired ScenarioArchiveService archiveService;
    @Autowired ScenarioRuntimePaths runtimePaths;
    @Autowired SaveStateStore saveRepo;
    @Autowired ObjectMapper om;

    private SaveState save() {
        return saveRepo.find(TurnPipeline.SLOT).orElseThrow();
    }

    @Test
    void draftPreviewUsesIsolatedRuntimeAndPublishCreatesNewScenarioWithoutTouchingExistingSaves() throws Exception {
        assertEquals("alpha", runtimePaths.activeScenarioId());
        // 构造 alpha 的运行时进度与秘密文件标记
        SaveState st = save();
        st.getData().put("turnNo", 2);
        st.getData().put("alphaMarker", "KEEP_ALPHA_RUNTIME");
        saveRepo.save(st);
        Path alphaSecrets = runtimePaths.secretsDir("alpha");
        Files.createDirectories(alphaSecrets);
        Files.writeString(alphaSecrets.resolve("alpha-marker.txt"), "ALPHA_SECRET", StandardCharsets.UTF_8);

        Map<String, Object> created = draftService.createDraft(Map.of("mode", "copy", "sourceId", "alpha", "name", "Draft Copy"));
        String draftId = String.valueOf(created.get("draftId"));
        // 修改草稿 manifest 名称（静态文件保持独立）
        String staticManifest = Files.readString(libraryRoot.resolve("alpha/scenario.json"), StandardCharsets.UTF_8);
        ObjectNode draftManifest = (ObjectNode) om.readTree(draftService.readFile(draftId, "scenario.json").get("content").toString());
        draftManifest.put("name", "Draft Variant");
        draftService.writeFile(draftId, "scenario.json", om.writerWithDefaultPrettyPrinter().writeValueAsString(draftManifest) + "\n", "test", "tester");
        assertTrue(draftService.validate(draftId).isValid());

        // 有校验错误时禁止试玩
        String validManifest = String.valueOf(draftService.readFile(draftId, "scenario.json").get("content"));
        draftService.writeFile(draftId, "scenario.json", "{}", "break", "tester");
        IllegalArgumentException blocked = assertThrows(IllegalArgumentException.class, () -> previewService.startPreview(draftId));
        assertTrue(blocked.getMessage().contains("validation error"));
        assertEquals("alpha", runtimePaths.activeScenarioId());
        draftService.writeFile(draftId, "scenario.json", validManifest, "restore", "tester");
        assertTrue(draftService.validate(draftId).isValid());

        // 启动试玩：隔离运行时 preview_<draftId>
        Map<String, Object> started = previewService.startPreview(draftId);
        assertEquals(true, started.get("preview"));
        String previewId = String.valueOf(started.get("previewId"));
        assertTrue(previewId.startsWith("preview_"));
        assertEquals(previewId, runtimePaths.activeScenarioId());
        assertEquals("Draft Variant", save().getData().get("scenarioName"));
        assertNull(save().getData().get("alphaMarker"));
        assertTrue(Files.isDirectory(runtimeRoot.resolve(previewId).resolve("saves/current")));
        assertEquals(true, previewService.status().get("preview"));
        assertEquals("alpha", previewService.status().get("previousId"));
        // 试玩期间禁止删除试玩来源剧本，避免退出试玩时原剧本/存档丢失
        IllegalArgumentException originBlocked = assertThrows(IllegalArgumentException.class,
                () -> archiveService.deleteScenario("alpha"));
        assertTrue(originBlocked.getMessage().contains("draft preview"));
        assertTrue(Files.isRegularFile(libraryRoot.resolve("alpha/scenario.json")));
        // 试玩期间的修改与秘密文件不会污染 alpha
        save().getData().put("previewOnlyMarker", "PREVIEW_ONLY");
        saveRepo.save(save());
        Files.createDirectories(runtimePaths.secretsDir(previewId));
        Files.writeString(runtimePaths.secretsDir(previewId).resolve("preview-marker.txt"), "PREVIEW", StandardCharsets.UTF_8);

        // 退出试玩：恢复 alpha 运行时与存档，清理 preview 运行时目录与标记
        Map<String, Object> stopped = previewService.stopPreview();
        assertEquals(true, stopped.get("stopped"));
        assertEquals("alpha", runtimePaths.activeScenarioId());
        assertEquals("Alpha Scenario", save().getData().get("scenarioName"));
        assertEquals("KEEP_ALPHA_RUNTIME", save().getData().get("alphaMarker"));
        assertNull(save().getData().get("previewOnlyMarker"));
        assertTrue(Files.exists(alphaSecrets.resolve("alpha-marker.txt")));
        assertFalse(Files.exists(runtimeRoot.resolve(previewId)));
        assertFalse(Files.exists(runtimePaths.previewOriginMarker()));
        // 草稿与静态 alpha 文件均未被试玩改写
        assertTrue(String.valueOf(draftService.readFile(draftId, "scenario.json").get("content")).contains("Draft Variant"));
        assertEquals(staticManifest, Files.readString(libraryRoot.resolve("alpha/scenario.json"), StandardCharsets.UTF_8));

        // 发布：生成新剧本，不覆盖 alpha，也不影响当前活动剧本与存档
        Map<String, Object> published = draftService.publish(draftId, Map.of("name", "Published Variant", "keepDraft", true));
        String newId = String.valueOf(published.get("id"));
        assertNotEquals("alpha", newId);
        assertTrue(Files.isRegularFile(libraryRoot.resolve(newId).resolve("scenario.json")));
        List<Map<String, Object>> library = libraryService.list();
        assertTrue(library.stream().anyMatch(s -> newId.equals(s.get("id")) && "Published Variant".equals(s.get("name"))));
        assertEquals("alpha", runtimePaths.activeScenarioId());
        assertEquals("KEEP_ALPHA_RUNTIME", save().getData().get("alphaMarker"));

        // 打开新发布的剧本：独立存档，不污染 alpha
        Map<String, Object> openedNew = runtimeService.openScenario(newId);
        assertEquals(true, openedNew.get("fresh"));
        assertEquals(newId, runtimePaths.activeScenarioId());
        assertEquals("Published Variant", save().getData().get("scenarioName"));
        assertNull(save().getData().get("alphaMarker"));
        // 再切回 alpha，原进度仍在
        runtimeService.openScenario("alpha");
        assertEquals("alpha", runtimePaths.activeScenarioId());
        assertEquals("KEEP_ALPHA_RUNTIME", save().getData().get("alphaMarker"));
        assertEquals("Alpha Scenario", save().getData().get("scenarioName"));

        // 服务重启恢复未退出的试玩会话
        Map<String, Object> startedAgain = previewService.startPreview(draftId);
        assertEquals(true, startedAgain.get("preview"));
        assertTrue(previewService.recoverInterruptedPreview());
        assertEquals("alpha", runtimePaths.activeScenarioId());
        assertEquals("KEEP_ALPHA_RUNTIME", save().getData().get("alphaMarker"));
        assertFalse(Files.exists(runtimeRoot.resolve(previewId)));
    }
}
