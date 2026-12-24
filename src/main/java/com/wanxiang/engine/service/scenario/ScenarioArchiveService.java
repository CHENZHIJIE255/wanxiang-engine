package com.wanxiang.engine.service.scenario;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.i18n.ResourceMessages;
import com.wanxiang.engine.scenario.ScenarioManifest;
import com.wanxiang.engine.scenario.ScenarioPackage;
import com.wanxiang.engine.service.coordination.ApplicationCoordinator;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.store.ArcStore;
import com.wanxiang.engine.service.store.FileStore;
import com.wanxiang.engine.service.turn.TurnPipeline;
import com.wanxiang.engine.service.turn.TurnSnapshotService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 剧本压缩包导入/导出：
 * - importAsNew：把 zip 作为新剧本加入剧本库（不切换当前活动剧本、不影响任何存档）；
 * - importZip：旧接口兼容，替换当前活动剧本并重置该剧本存档；
 * - exportZip：导出当前活动剧本，或导出剧本库中的指定剧本。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScenarioArchiveService {

    private static final long MAX_ARCHIVE_BYTES = 20L * 1024 * 1024;

    private final ObjectMapper om;
    private final ScenarioPackageStore packageStore;
    private final ScenarioLoader scenarioLoader;
    private final ScenarioPromptService scenarioPromptService;
    private final TurnPipeline turnPipeline;
    private final ApplicationCoordinator coordinator;
    private final TurnSnapshotService turnSnapshotService;
    private final ScenarioRuntimePaths runtimePaths;
    private final ActorReader actorReader;
    private final ArcStore arcStore;
    private final FileStore fileStore;

    public String exportFilename() {
        return exportFilename(runtimePaths.activeScenarioId());
    }

    public String exportFilename(String id) {
        try {
            Path dir = resolveExportDir(id);
            ScenarioManifest man = ScenarioPackage.readManifest(fileStore, dir, om);
            String sid = man.getScenarioId() == null || man.getScenarioId().isBlank()
                    ? (id == null ? "scenario" : id) : man.getScenarioId();
            String safe = ScenarioRuntimePaths.sanitizeId(sid);
            return "scenario-" + safe + ".zip";
        } catch (Exception e) {
            return "scenario.zip";
        }
    }

    public byte[] exportZip() throws Exception {
        if (runtimePaths.activeScenarioId() == null) throw new IllegalStateException("No active scenario selected");
        return exportZip(runtimePaths.activeScenarioDir());
    }

    public byte[] exportZip(String id) throws Exception {
        return exportZip(resolveExportDir(id));
    }

    private byte[] exportZip(Path root) throws Exception {
        Path abs = root.toAbsolutePath().normalize();
        if (!packageStore.isDirectory(abs)) throw new IllegalArgumentException("Scenario directory does not exist: " + abs);
        return packageStore.zipDirectory(abs);
    }

    private Path resolveExportDir(String id) {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Scenario ID is required");
        String activeId = runtimePaths.activeScenarioId();
        Path activeDir = runtimePaths.activeScenarioDirOrNull();
        Path dir;
        if (id.equals(activeId) && activeDir != null) {
            dir = activeDir;
        } else {
            if (!runtimePaths.isValidId(id)) throw new IllegalArgumentException("Invalid scenario ID: " + id);
            dir = runtimePaths.scenarioDir(id);
        }
        Path abs = dir.toAbsolutePath().normalize();
        if (!packageStore.isRegularFile(abs.resolve("scenario.json"))) throw new IllegalArgumentException("Scenario does not exist: " + id);
        return abs;
    }

    /**
     * 非破坏性导入：把 zip 校验后加入剧本库，自动生成不冲突的目录 ID。
     * 不切换活动剧本，不触碰数据库或任何剧本的运行时存档。
     */
    public Map<String, Object> importAsNew(byte[] bytes) throws Exception {
        if (bytes == null || bytes.length == 0) throw new IllegalArgumentException("Uploaded zip is empty");
        if (bytes.length > MAX_ARCHIVE_BYTES) throw new IllegalArgumentException("Zip exceeds the 20MB limit");
        Path libraryRoot = runtimePaths.scenariosRoot();
        packageStore.createDirectories(libraryRoot);
        Path temp = libraryRoot.resolve(".import-" + UUID.randomUUID());
        packageStore.createDirectories(temp);
        try {
            packageStore.extractZip(bytes, temp);
            Path root = packageStore.findScenarioRoot(temp);
            String name = validateScenario(fileStore, root, om);
            ScenarioManifest manifest = ScenarioPackage.readManifest(fileStore, root, om);
            String rawId = manifest.getScenarioId() == null ? "" : manifest.getScenarioId();
            if (rawId.isBlank() && root.getFileName() != null) rawId = root.getFileName().toString();
            String baseId = ScenarioRuntimePaths.sanitizeId(rawId);

            return coordinator.withTurnLock(() -> {
                String id = baseId;
                int suffix = 2;
                while (packageStore.exists(runtimePaths.scenarioDir(id)) || packageStore.exists(runtimePaths.perScenarioDir(id))) {
                    id = baseId + "-" + suffix++;
                }
                Path target = runtimePaths.scenarioDir(id);
                packageStore.move(root, target);
                Map<String, Object> res = new LinkedHashMap<>();
                res.put("imported", true);
                res.put("mode", "new");
                res.put("id", id);
                res.put("scenario", name);
                log.info("剧本已导入剧本库：{}（{}）", id, name);
                return res;
            });
        } finally {
            packageStore.deleteTree(temp);
        }
    }

    /**
     * 删除剧本库中的非活动剧本：同时删除剧本目录与独立运行时目录（存档/快照/秘密/审计/override）。
     * 活动剧本禁止删除，避免破坏数据库活动剧本归属与存档；需先在门户切换到其他剧本。
     */
    public Map<String, Object> deleteScenario(String id) throws Exception {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Scenario ID is required");
        String targetId = runtimePaths.requireSafeId(id);
        if (runtimePaths.isPreviewRuntimeId(targetId)) {
            throw new IllegalArgumentException("Cannot delete a preview runtime: " + id);
        }
        ensureDeletable(targetId);
        return coordinator.withTurnLock(() -> {
            ensureDeletable(targetId);
            Path dir = runtimePaths.scenarioDir(targetId);
            if (!packageStore.isRegularFile(dir.resolve("scenario.json"))) {
                throw new IllegalArgumentException("Scenario does not exist: " + id);
            }
            String name = targetId;
            try {
                ScenarioManifest manifest = ScenarioPackage.readManifest(fileStore, dir, om);
                if (manifest.getName() != null && !manifest.getName().isBlank()) name = manifest.getName();
            } catch (Exception ignored) {
                log.debug("删除前读取剧本名称失败：{}（{}）", targetId, ignored.getMessage());
            }
            packageStore.deleteTree(dir);
            Path runtimeDir = runtimePaths.perScenarioDir(targetId);
            if (fileStore.exists(runtimeDir)) fileStore.deleteTree(runtimeDir);
            if (fileStore.exists(dir) || fileStore.exists(runtimeDir)) {
                log.error("剧本删除未完全清理：{}（libraryExists={}, runtimeExists={}）",
                        targetId, fileStore.exists(dir), fileStore.exists(runtimeDir));
                throw new IllegalStateException("Failed to completely delete scenario: " + targetId);
            }
            Map<String, Object> res = new LinkedHashMap<>();
            res.put("deleted", true);
            res.put("id", targetId);
            res.put("scenario", name);
            log.info("剧本已删除：{}（{}）", targetId, name);
            return res;
        });
    }

    private void ensureDeletable(String targetId) {
        if (targetId.equals(runtimePaths.activeScenarioId())) {
            throw new IllegalArgumentException("Cannot delete the active scenario; open another scenario first");
        }
        if (runtimePaths.isPreviewRuntimeId(runtimePaths.activeScenarioId())) {
            String originId = previewOriginId();
            if (originId == null) {
                throw new IllegalArgumentException("Cannot delete scenarios while a draft preview is active; stop preview first");
            }
            if (targetId.equals(originId)) {
                throw new IllegalArgumentException("Cannot delete the origin scenario of the active draft preview; stop preview first");
            }
        }
    }

    private String previewOriginId() {
        Path marker = runtimePaths.previewOriginMarker();
        if (!fileStore.isRegularFile(marker)) return null;
        try {
            Map<?, ?> raw = om.readValue(fileStore.readString(marker), Map.class);
            Object id = raw.get("id");
            String value = id == null ? "" : String.valueOf(id).trim();
            return value.isEmpty() ? null : value;
        } catch (Exception e) {
            log.warn("读取试玩来源标记失败：{}", e.getMessage());
            return null;
        }
    }

    /** 旧接口兼容：把 zip 替换当前活动剧本目录，并重置该剧本存档与运行时文件 */
    public Map<String, Object> importZip(byte[] bytes) throws Exception {
        if (bytes == null || bytes.length == 0) throw new IllegalArgumentException("Uploaded zip is empty");
        if (bytes.length > MAX_ARCHIVE_BYTES) throw new IllegalArgumentException("Zip exceeds the 20MB limit");
        if (runtimePaths.activeScenarioId() == null || runtimePaths.activeScenarioDirOrNull() == null) {
            throw new IllegalStateException("No active scenario selected");
        }
        String activeId = runtimePaths.activeScenarioId();
        Path current = runtimePaths.activeScenarioDir();
        Path parent = current.getParent();
        packageStore.createDirectories(parent);
        Path temp = parent.resolve(".import-" + UUID.randomUUID());
        packageStore.createDirectories(temp);
        try {
            packageStore.extractZip(bytes, temp);
            Path root = packageStore.findScenarioRoot(temp);
            String scenarioName = validateScenario(fileStore, root, om);

            return coordinator.withTurnLock(() -> {
                Path backup = parent.resolve("." + current.getFileName() + "-backup-" + System.currentTimeMillis());
                boolean hadCurrent = packageStore.exists(current);
                if (hadCurrent) packageStore.move(current, backup);
                try {
                    packageStore.move(root, current);
                    scenarioLoader.reloadFrom(current);
                    runtimePaths.setActive(activeId, current);
                    scenarioPromptService.reload();
                    // 清理上一局的秘密运行时文件、prompt 审计与回滚快照，避免残留
                    turnPipeline.resetRuntimeArtifacts();
                    turnPipeline.resetSnapshotsAndCaptureCurrent();
                    turnSnapshotService.exportPlayState(runtimePaths.playStateDir());
                    if (hadCurrent) packageStore.deleteTree(backup);
                    Map<String, Object> res = new LinkedHashMap<>();
                    res.put("imported", true);
                    res.put("mode", "replace");
                    res.put("id", activeId);
                    res.put("scenario", scenarioName);
                    res.put("actors", actorReader.count());
                    res.put("nodes", arcStore.countNodes());
                    log.info("当前剧本已替换：{}（{}，{} 个角色，{} 个节点）", scenarioName, activeId, actorReader.count(), arcStore.countNodes());
                    return res;
                } catch (Exception e) {
                    try {
                        if (packageStore.exists(current)) packageStore.deleteTree(current);
                        if (hadCurrent && packageStore.exists(backup)) packageStore.move(backup, current);
                    } catch (Exception restoreErr) {
                        log.error("恢复导入前剧本目录失败：{}", restoreErr.getMessage());
                    }
                    throw e;
                }
            });
        } finally {
            packageStore.deleteTree(temp);
        }
    }

    /** 导入前完整性校验：使用统一的 ScenarioValidator（入口/引用/ID 唯一性/字段长度/路径） */
    static String validateScenario(FileStore fileStore, Path root, ObjectMapper om) throws Exception {
        List<String> errors = ScenarioValidator.validate(fileStore, root, om);
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException(String.join("; ", errors));
        }
        ScenarioManifest manifest = ScenarioPackage.readManifest(fileStore, root, om);
        String name = manifest.getName() == null ? "" : manifest.getName();
        return name.isBlank() ? ResourceMessages.get("common", manifest.getLanguage(), "scenario.untitled") : name;
    }
}
