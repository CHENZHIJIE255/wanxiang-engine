package com.wanxiang.engine.service.scenario;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.scenario.ScenarioManifest;
import com.wanxiang.engine.scenario.ScenarioPackage;
import com.wanxiang.engine.service.coordination.ApplicationCoordinator;
import com.wanxiang.engine.service.player.PlayerCardOverrideService;
import com.wanxiang.engine.service.turn.TurnPipeline;
import com.wanxiang.engine.service.turn.TurnSnapshotService;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.store.SaveStateStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * 多剧本运行时管理（方案 A）：
 * - 数据库同一时间只装一个活动剧本；
 * - 每个剧本独立保存 saves/current 存档包、secrets、audit、snapshots；
 * - 切换时在 turnLock 内：切出保存 → 加载目标剧本静态数据 → 恢复目标存档/初始化 turn0。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScenarioRuntimeService implements ApplicationRunner {

    private final ScenarioRuntimePaths runtimePaths;
    private final ScenarioLoader scenarioLoader;
    private final ScenarioPromptService scenarioPromptService;
    private final TurnSnapshotService turnSnapshotService;
    private final TurnPipeline turnPipeline;
    private final ApplicationCoordinator coordinator;
    private final PlayerCardOverrideService playerCardOverrideService;
    private final SaveStateStore saveStateStore;
    private final ObjectMapper om;

    @Override
    public void run(ApplicationArguments args) throws Exception {
        coordinator.withTurnLock(() -> {
            initializeOnStartup();
            return null;
        });
    }

    private void initializeOnStartup() throws Exception {
        Files.createDirectories(runtimePaths.runtimeRoot());
        // 草稿试玩恢复由 editor 模块的 DraftPreviewRecoveryRunner 在更高优先级先执行
        String markerId = runtimePaths.readMarker();
        boolean hadMarker = markerId != null && runtimePaths.isValidId(markerId);

        String activeId = null;
        Path activeDir = null;
        if (hadMarker) {
            activeDir = runtimePaths.resolveActiveScenarioDir(markerId);
            if (activeDir != null) activeId = markerId;
            else log.warn("活动剧本标记指向的剧本不存在：{}，将重新选择初始剧本", markerId);
        }
        if (activeId == null) {
            String legacyId = runtimePaths.legacyScenarioId();
            Path legacyDir = runtimePaths.legacyScenarioDir();
            if (legacyId != null && legacyDir != null && Files.isRegularFile(legacyDir.resolve("scenario.json"))) {
                activeId = legacyId;
                activeDir = legacyDir;
            } else {
                List<String> ids = runtimePaths.listLibraryIds();
                if (!ids.isEmpty()) {
                    activeId = ids.get(0);
                    activeDir = runtimePaths.scenarioDir(activeId);
                }
            }
        }
        // 数据库里的存档自带 scenarioKey：活动标记丢失/不一致时以数据库归属为准，避免把旧存档套到别的剧本上
        SaveState existingSave = saveStateStore.find(TurnPipeline.SLOT).orElse(null);
        String savedKey = existingSave == null ? "" : SaveStateData.of(existingSave).scenarioKey().trim();
        if (!savedKey.isEmpty()) {
            Path savedDir = runtimePaths.resolveActiveScenarioDir(savedKey);
            if (savedDir == null) {
                throw new IllegalStateException("The database save belongs to scenario \"" + savedKey + "\", but its directory is missing from the scenario library; "
                        + "startup was refused to avoid mixing scenario data. Restore the scenario directory or back up/archive the database save.");
            }
            if (activeId == null || !savedKey.equals(activeId)) {
                log.warn("活动标记/初始剧本（{}）与数据库存档归属（{}）不一致，按数据库存档切回 {}",
                        activeId == null ? "无" : activeId, savedKey, savedKey);
                activeId = savedKey;
                activeDir = savedDir;
            }
        }
        if (activeId == null) {
            log.warn("剧本库为空（{}），未选择活动剧本；请通过门户导入或新建剧本。", runtimePaths.scenariosRoot());
            return;
        }
        runtimePaths.setActive(activeId, activeDir);

        // 旧单剧本布局迁移：仅首次启动且使用默认 data/scenarios 布局时，把旧的 data/{secrets,audit,snapshots} 复制到该剧本目录
        if (!hadMarker && runtimePaths.isDefaultRuntimeLayout() && !runtimePaths.usesLegacyOverrides()) {
            migrateLegacyRuntimeDirs(activeId);
        }

        boolean fresh = scenarioLoader.startupLoad(activeDir);
        scenarioPromptService.reload();
        if (fresh) {
            turnPipeline.resetRuntimeArtifacts();
            turnSnapshotService.resetAndCaptureCurrent();
        } else {
            turnSnapshotService.ensureSnapshotForCurrentTurn();
        }
        // 运行时自定义主角覆盖优先于静态主角卡
        playerCardOverrideService.applyActiveOverrides();
        try {
            turnSnapshotService.exportPlayState(runtimePaths.playStateDir());
        } catch (Exception e) {
            // 数据库里的活动剧本仍可直接运行；失败只影响切出时的旧存档包，不阻断启动
            log.warn("启动时保存当前剧本进度包失败（不影响继续游玩）：{}", e.getMessage());
        }
        log.info("启动加载活动剧本：{}（{}，{}）", activeId, activeDir, fresh ? "首次导入" : "沿用现有存档");
    }

    private void migrateLegacyRuntimeDirs(String activeId) {
        Path oldSecrets = Path.of("data/secrets").toAbsolutePath().normalize();
        Path oldAudit = Path.of("data/audit").toAbsolutePath().normalize();
        Path oldSnapshots = Path.of("data/snapshots").toAbsolutePath().normalize();
        copyLegacyIfMissing(oldSecrets, runtimePaths.secretsDir(activeId));
        copyLegacyIfMissing(oldAudit, runtimePaths.auditDir(activeId));
        copyLegacyIfMissing(oldSnapshots, runtimePaths.snapshotsDir(activeId));
    }

    private void copyLegacyIfMissing(Path src, Path dst) {
        try {
            if (!Files.isDirectory(src) || Files.exists(dst)) return;
            copyTree(src, dst);
            log.info("已迁移旧运行时目录：{} → {}", src, dst);
        } catch (Exception e) {
            log.warn("迁移旧运行时目录失败（{} → {}）：{}", src, dst, e.getMessage());
        }
    }

    /** 打开/切换活动剧本（门户点击进入） */
    public Map<String, Object> openScenario(String id) throws Exception {
        String targetId = runtimePaths.requireSafeId(id);
        Path targetDir = runtimePaths.resolveActiveScenarioDir(targetId);
        if (targetDir == null || !Files.isRegularFile(targetDir.resolve("scenario.json"))) {
            throw new IllegalArgumentException("Scenario does not exist or is missing scenario.json: " + id);
        }
        // 目标就是当前活动剧本且已有存档：直接返回 noop，避免在上一回合仍在生成时被 turnLock 卡住
        String oldId = runtimePaths.activeScenarioId();
        Path oldDir = runtimePaths.activeScenarioDirOrNull();
        if (targetId.equals(oldId) && oldDir != null && oldDir.equals(targetDir) && saveStateStore.exists(TurnPipeline.SLOT)) {
            return openResult(targetId, readName(targetDir), false, false, true);
        }
        return coordinator.withTurnLock(() -> doOpenScenario(id));
    }

    private Map<String, Object> doOpenScenario(String id) throws Exception {
        String targetId = runtimePaths.requireSafeId(id);
        Path targetDir = runtimePaths.resolveActiveScenarioDir(targetId);
        if (targetDir == null || !Files.isRegularFile(targetDir.resolve("scenario.json"))) {
            throw new IllegalArgumentException("Scenario does not exist or is missing scenario.json: " + id);
        }
        String name = readName(targetDir);

        String oldId = runtimePaths.activeScenarioId();
        Path oldDir = runtimePaths.activeScenarioDirOrNull();
        if (targetId.equals(oldId) && oldDir != null && oldDir.equals(targetDir) && saveStateStore.exists(TurnPipeline.SLOT)) {
            return openResult(targetId, name, false, false, true);
        }

        boolean oldWasPreview = runtimePaths.isPreviewRuntimeId(oldId);
        boolean savedOld = false;
        if (oldId != null && oldDir != null && !oldWasPreview && saveStateStore.exists(TurnPipeline.SLOT)) {
            // 1) 切出：保存当前剧本进度（失败则中止切换，保持旧剧本原样）
            turnSnapshotService.exportPlayState(runtimePaths.playStateDir(oldId));
            savedOld = true;
        }

        boolean switched = false;
        try {
            // 2) 加载目标剧本静态数据到当前数据库
            scenarioLoader.reloadFrom(targetDir);
            runtimePaths.setActive(targetId, targetDir);
            switched = true;
            scenarioPromptService.reload();

            // 3) 恢复目标存档；没有存档则初始化 turn0
            Path targetSave = runtimePaths.playStateDir(targetId);
            boolean restored = false;
            boolean fresh = false;
            if (turnSnapshotService.hasPlayState(targetSave)) {
                turnSnapshotService.importPlayState(targetSave, targetDir);
                turnSnapshotService.ensureSnapshotForCurrentTurn();
                restored = true;
            } else {
                turnPipeline.resetRuntimeArtifacts();
                turnSnapshotService.resetAndCaptureCurrent();
                turnSnapshotService.exportPlayState(targetSave);
                fresh = true;
            }
            if (oldWasPreview && oldId != null) {
                deleteTree(runtimePaths.perScenarioDir(oldId));
                try { java.nio.file.Files.deleteIfExists(runtimePaths.previewOriginMarker()); } catch (Exception ignored) { }
            }
            log.info("已打开剧本：{}（{}）", targetId, restored ? "恢复存档" : "新开局");
            return openResult(targetId, name, restored, fresh, false);
        } catch (Exception e) {
            log.error("切换剧本失败（{} → {}），尝试恢复原剧本：{}", oldId, targetId, e.getMessage());
            if (switched && oldId != null && oldDir != null) {
                try {
                    scenarioLoader.reloadFrom(oldDir);
                    runtimePaths.setActive(oldId, oldDir);
                    scenarioPromptService.reload();
                    Path oldSave = runtimePaths.playStateDir(oldId);
                    if (savedOld && turnSnapshotService.hasPlayState(oldSave)) {
                        turnSnapshotService.importPlayState(oldSave, oldDir);
                        turnSnapshotService.ensureSnapshotForCurrentTurn();
                    } else {
                        turnPipeline.resetRuntimeArtifacts();
                        turnSnapshotService.resetAndCaptureCurrent();
                    }
                    log.info("已恢复切换前的活动剧本：{}", oldId);
                } catch (Exception restoreErr) {
                    log.error("恢复原剧本失败：{}", restoreErr.getMessage());
                    e.addSuppressed(restoreErr);
                }
            }
            if (e instanceof IllegalArgumentException iae) throw iae;
            throw e;
        }
    }

    private Map<String, Object> openResult(String id, String name, boolean restored, boolean fresh, boolean noop) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("opened", true);
        out.put("active", true);
        out.put("id", id);
        out.put("name", name);
        out.put("restored", restored);
        out.put("fresh", fresh);
        out.put("noop", noop);
        return out;
    }

    private String readName(Path root) {
        try {
            ScenarioManifest man = ScenarioPackage.readManifest(root, om);
            String name = man.getName();
            return name == null || name.isBlank()
                    ? (root.getFileName() == null ? "未命名剧本" : root.getFileName().toString()) : name;
        } catch (Exception e) {
            return root.getFileName() == null ? "未命名剧本" : root.getFileName().toString();
        }
    }

    private static void deleteTree(Path path) {
        if (path == null || !Files.exists(path)) return;
        try (Stream<Path> walk = Files.walk(path)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try { Files.deleteIfExists(p); } catch (Exception ignored) { }
            });
        } catch (Exception ignored) { }
    }

    private static void copyTree(Path src, Path dst) throws Exception {
        Path base = src.toAbsolutePath().normalize();
        Path targetBase = dst.toAbsolutePath().normalize();
        try (Stream<Path> walk = Files.walk(base)) {
            for (Path p : walk.sorted().toList()) {
                Path target = targetBase.resolve(base.relativize(p).toString());
                if (Files.isDirectory(p)) {
                    Files.createDirectories(target);
                } else {
                    Files.createDirectories(target.getParent());
                    Files.copy(p, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }
}
