package com.wanxiang.engine.editor.draft;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.repo.SaveRepo;
import com.wanxiang.engine.scenario.ScenarioManifest;
import com.wanxiang.engine.scenario.ScenarioPackage;
import com.wanxiang.engine.scenario.ValidationResult;
import com.wanxiang.engine.service.LocalLogService;
import com.wanxiang.engine.service.scenario.ScenarioLoader;
import com.wanxiang.engine.service.scenario.ScenarioPromptService;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import com.wanxiang.engine.service.turn.TurnPipeline;
import com.wanxiang.engine.service.turn.TurnSnapshotService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * 草稿试玩隔离运行时：
 * - 试玩前要求 error=0；
 * - 使用独立运行时 ID（preview_<draftId>）与独立目录（secrets/audit/snapshots/saves），
 *   不会写入草稿目录、原剧本目录或原剧本的存档/覆盖；
 * - 试玩期间记录原活动剧本到 <runtimeRoot>/.preview-origin.json，退出试玩或重启恢复时切回；
 * - 服务重启若停留在试玩状态，自动恢复到原剧本存档。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DraftPreviewService {

    private final DraftService draftService;
    private final ScenarioRuntimePaths runtimePaths;
    private final ScenarioLoader scenarioLoader;
    private final ScenarioPromptService scenarioPromptService;
    private final TurnPipeline turnPipeline;
    private final TurnSnapshotService turnSnapshotService;
    private final SaveRepo saveRepo;
    private final ObjectMapper om;
    private final LocalLogService localLogService;

    public Map<String, Object> status() {
        String activeId = runtimePaths.activeScenarioId();
        boolean preview = runtimePaths.isPreviewRuntimeId(activeId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("preview", preview);
        out.put("activeId", activeId);
        if (preview) {
            out.put("previewId", activeId);
            out.put("draftId", draftIdFromPreviewId(activeId));
            out.put("name", readName(runtimePaths.activeScenarioDirOrNull()));
        }
        JsonNode origin = readOrigin();
        if (origin != null && origin.hasNonNull("id")) out.put("previousId", origin.path("id").asText());
        return out;
    }

    public Map<String, Object> startPreview(String draftId) throws Exception {
        ValidationResult validation = draftService.validate(draftId);
        if (!validation.isValid()) {
            String detail = validation.getErrors().stream().limit(3).map(i -> i.message())
                    .reduce((a, b) -> a + "; " + b).orElse("");
            throw new IllegalArgumentException("Draft has " + validation.getErrorCount()
                    + " validation error(s); fix them before preview: " + detail);
        }
        return turnPipeline.withTurnLock(() -> doStartPreview(draftId));
    }

    private Map<String, Object> doStartPreview(String draftId) throws Exception {
        Path draftDir = runtimePaths.draftDir(draftId);
        if (!Files.isRegularFile(draftDir.resolve("scenario.json"))) {
            throw new IllegalArgumentException("Draft not found or missing scenario.json: " + draftId);
        }
        String oldId = runtimePaths.activeScenarioId();
        Path oldDir = runtimePaths.activeScenarioDirOrNull();
        if (oldId != null && !runtimePaths.isPreviewRuntimeId(oldId) && oldDir != null) {
            if (saveRepo.existsById(TurnPipeline.SLOT)) {
                turnSnapshotService.exportPlayState(runtimePaths.playStateDir(oldId));
            }
            writeOrigin(oldId);
        }
        String previewId = ScenarioRuntimePaths.previewRuntimeId(draftId);
        Path previewRuntimeDir = runtimePaths.perScenarioDir(previewId);
        deleteTree(previewRuntimeDir);
        scenarioLoader.reloadFrom(draftDir);
        runtimePaths.setActive(previewId, draftDir);
        scenarioPromptService.reload();
        turnPipeline.resetRuntimeArtifacts();
        turnSnapshotService.resetAndCaptureCurrent();
        turnSnapshotService.exportPlayState(runtimePaths.playStateDir(previewId));
        localLogService.activity("editor", "preview_start",
                Map.of("draftId", draftId, "previewId", previewId, "previousId", oldId == null ? "" : oldId));
        log.info("开始草稿试玩：{}（draft={}，原剧本={}）", previewId, draftId, oldId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("preview", true);
        out.put("active", true);
        out.put("previewId", previewId);
        out.put("draftId", draftId);
        out.put("name", readName(draftDir));
        out.put("previousId", oldId);
        return out;
    }

    public Map<String, Object> stopPreview() throws Exception {
        return turnPipeline.withTurnLock(this::doStopPreview);
    }

    private Map<String, Object> doStopPreview() throws Exception {
        String activeId = runtimePaths.activeScenarioId();
        if (activeId == null || !runtimePaths.isPreviewRuntimeId(activeId)) {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("stopped", false);
            out.put("preview", false);
            return out;
        }
        String previewId = activeId;
        String originId = originId();
        Path restoreDir = originId == null ? null : runtimePaths.resolveActiveScenarioDir(originId);
        if (restoreDir == null) {
            List<String> ids = runtimePaths.listLibraryIds();
            if (!ids.isEmpty()) {
                originId = ids.get(0);
                restoreDir = runtimePaths.scenarioDir(originId);
            }
        }
        if (restoreDir == null) {
            throw new IllegalStateException("No previous scenario is available to restore; import or create a scenario first");
        }
        restoreScenario(originId, restoreDir);
        deleteTree(runtimePaths.perScenarioDir(previewId));
        clearOrigin();
        localLogService.activity("editor", "preview_stop", Map.of("previewId", previewId, "restoredId", originId));
        log.info("退出草稿试玩，已恢复剧本：{}", originId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("stopped", true);
        out.put("preview", false);
        out.put("active", true);
        out.put("id", originId);
        out.put("name", readName(restoreDir));
        return out;
    }

    /** 服务重启时若活动标记仍是 preview_*，恢复到原剧本及其存档；返回 true 表示已恢复 */
    public boolean recoverInterruptedPreview() {
        String markerId = runtimePaths.readMarker();
        if (!runtimePaths.isPreviewRuntimeId(markerId)) return false;
        try {
            String originId = originId();
            Path restoreDir = originId == null ? null : runtimePaths.resolveActiveScenarioDir(originId);
            if (restoreDir == null) {
                List<String> ids = runtimePaths.listLibraryIds();
                for (String candidate : ids) {
                    Path dir = runtimePaths.scenarioDir(candidate);
                    if (Files.isRegularFile(dir.resolve("scenario.json"))) {
                        originId = candidate;
                        restoreDir = dir;
                        break;
                    }
                }
            }
            if (restoreDir == null) {
                log.warn("检测到草稿试玩状态（{}），但没有可恢复的正式剧本", markerId);
                return false;
            }
            restoreScenario(originId, restoreDir);
            deleteTree(runtimePaths.perScenarioDir(markerId));
            clearOrigin();
            log.warn("检测到服务重启前未退出的草稿试玩（{}），已恢复到剧本 {} 及其存档", markerId, originId);
            localLogService.activity("editor", "preview_recover", Map.of("previewId", markerId, "restoredId", originId));
            return true;
        } catch (Exception e) {
            log.error("恢复未退出的草稿试玩失败：{}", e.getMessage());
            localLogService.error("editor", "Failed to recover interrupted preview", e, Map.of("markerId", markerId));
            return false;
        }
    }

    private void restoreScenario(String scenarioId, Path restoreDir) throws Exception {
        scenarioLoader.reloadFrom(restoreDir);
        runtimePaths.setActive(scenarioId, restoreDir);
        scenarioPromptService.reload();
        Path save = runtimePaths.playStateDir(scenarioId);
        if (turnSnapshotService.hasPlayState(save)) {
            turnSnapshotService.importPlayState(save, restoreDir);
            turnSnapshotService.ensureSnapshotForCurrentTurn();
        } else {
            turnPipeline.resetRuntimeArtifacts();
            turnSnapshotService.resetAndCaptureCurrent();
            turnSnapshotService.exportPlayState(save);
        }
    }

    private String draftIdFromPreviewId(String previewId) {
        if (previewId == null || !previewId.startsWith("preview_")) return "";
        return previewId.substring("preview_".length());
    }

    private String originId() {
        JsonNode origin = readOrigin();
        if (origin == null) return null;
        String id = origin.path("id").asText("").trim();
        return id.isEmpty() ? null : id;
    }

    private JsonNode readOrigin() {
        Path marker = runtimePaths.previewOriginMarker();
        if (!Files.isRegularFile(marker)) return null;
        try {
            return om.readTree(marker.toFile());
        } catch (Exception e) {
            return null;
        }
    }

    private void writeOrigin(String scenarioId) {
        try {
            Path marker = runtimePaths.previewOriginMarker();
            Files.createDirectories(marker.getParent());
            Path tmp = marker.resolveSibling("." + marker.getFileName() + "." + UUID.randomUUID().toString().substring(0, 8) + ".tmp");
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("id", scenarioId);
            map.put("time", java.time.Instant.now().toString());
            Files.writeString(tmp, om.writeValueAsString(map) + "\n", StandardCharsets.UTF_8);
            try {
                Files.move(tmp, marker, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (Exception e) {
                Files.move(tmp, marker, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception e) {
            log.warn("写入试玩来源标记失败：{}", e.getMessage());
        }
    }

    private void clearOrigin() {
        try { Files.deleteIfExists(runtimePaths.previewOriginMarker()); } catch (Exception ignored) { }
    }

    private String readName(Path dir) {
        if (dir == null) return "";
        try {
            ScenarioManifest manifest = ScenarioPackage.readManifest(dir, om);
            return manifest.getName() == null ? "" : manifest.getName();
        } catch (Exception e) {
            return dir.getFileName() == null ? "" : dir.getFileName().toString();
        }
    }

    private static void deleteTree(Path path) {
        if (path == null || !Files.exists(path)) return;
        try (Stream<Path> walk = Files.walk(path)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try { Files.deleteIfExists(p); } catch (Exception ignored) { }
            });
        } catch (Exception ignored) { }
    }
}
