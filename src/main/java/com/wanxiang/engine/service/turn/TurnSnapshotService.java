package com.wanxiang.engine.service.turn;

import com.wanxiang.engine.entity.Actor;
import com.wanxiang.engine.entity.Arc;
import com.wanxiang.engine.entity.ArcClue;
import com.wanxiang.engine.entity.Attitude;
import com.wanxiang.engine.entity.Belief;
import com.wanxiang.engine.entity.Event;
import com.wanxiang.engine.entity.EventActor;
import com.wanxiang.engine.entity.Memory;
import com.wanxiang.engine.entity.SaveState;
import com.wanxiang.engine.entity.ThreadItem;
import com.wanxiang.engine.repo.ActorRepo;
import com.wanxiang.engine.repo.ArcClueRepo;
import com.wanxiang.engine.repo.ArcRepo;
import com.wanxiang.engine.repo.AttitudeRepo;
import com.wanxiang.engine.repo.BeliefRepo;
import com.wanxiang.engine.repo.EventActorRepo;
import com.wanxiang.engine.repo.EventRepo;
import com.wanxiang.engine.repo.MemoryRepo;
import com.wanxiang.engine.repo.SaveRepo;
import com.wanxiang.engine.repo.ThreadRepo;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.player.PlayerCardOverrideService;
import com.wanxiang.engine.service.scenario.ScenarioLoader;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 回合快照与回滚：
 * - 只保存运行时状态（SaveState/Actor/Event/Memory/Attitude/Belief/Arc/ArcClue/Thread）+ secrets + audit；
 * - 静态设定表（WorldFact/Template/TextBlock/Membership/OrgKnowledge/ArcNode）不进入快照/存档包，
 *   恢复后再从当前剧本目录完整同步，避免大剧本每回合重复复制静态内容；
 * - 只保留最近 max-steps + 1 个快照；rollback(steps) 恢复运行时表与文件并裁剪后续快照（线性历史）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TurnSnapshotService {

    private static final Pattern TURN_DIR = Pattern.compile("^turn-(\\d{4,})$");

    private final SnapshotStore snapshotStore;
    private final SaveRepo saveRepo;
    private final ActorRepo actorRepo;
    private final EventRepo eventRepo;
    private final EventActorRepo eventActorRepo;
    private final MemoryRepo memoryRepo;
    private final AttitudeRepo attitudeRepo;
    private final BeliefRepo beliefRepo;
    private final ArcRepo arcRepo;
    private final ArcClueRepo arcClueRepo;
    private final ThreadRepo threadRepo;
    private final PlatformTransactionManager txManager;
    private final ScenarioRuntimePaths runtimePaths;
    private final ScenarioLoader scenarioLoader;
    private final PlayerCardOverrideService playerCardOverrideService;

    @Value("${wanxiang.rollback.max-steps:10}")
    private int maxSteps;

    // ================= 对外 API =================

    /** 每回合成功落库后保存当前状态快照（按当前 turnNo 命名并覆盖同回合快照） */
    public synchronized void captureCurrentSnapshot() {
        try {
            SaveState st = saveRepo.findById(TurnPipeline.SLOT).orElse(null);
            if (st == null) return;
            int turnNo = SaveStateData.of(st).turnNo();
            Path root = snapshotsRoot();
            Files.createDirectories(root);
            Path tmp = root.resolve(".turn-" + String.format("%04d", turnNo) + "-tmp-" + UUID.randomUUID());
            Files.createDirectories(tmp);
            try {
                writeSnapshot(tmp, st, turnNo);
                copyIfDir(runtimePaths.secretsDir(), tmp.resolve("secrets"));
                Path auditPrompts = runtimePaths.auditDir().resolve("prompts");
                copyIfDir(auditPrompts, tmp.resolve("audit/prompts"));
                Path target = root.resolve(String.format("turn-%04d", turnNo));
                deleteTree(target);
                try {
                    Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE);
                } catch (Exception e) {
                    Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (Exception e) {
                deleteTree(tmp);
                throw e;
            }
            pruneOldSnapshots();
        } catch (Exception e) {
            log.warn("保存回合快照失败（turn 继续，不影响正常游戏）：{}", e.getMessage());
        }
    }

    /** 如果当前回合还没有快照（例如旧存档首次进入新版本），补一个当前状态快照，保证可回滚的基线存在 */
    public synchronized void ensureSnapshotForCurrentTurn() {
        try {
            SaveState st = saveRepo.findById(TurnPipeline.SLOT).orElse(null);
            if (st == null) return;
            int turnNo = SaveStateData.of(st).turnNo();
            if (!Files.isDirectory(snapshotsRoot().resolve(String.format("turn-%04d", turnNo)))) {
                captureCurrentSnapshot();
            }
        } catch (Exception e) {
            log.warn("补建当前回合快照失败：{}", e.getMessage());
        }
    }

    /** reset / 剧本导入后：清空旧快照，并保存新的 turn0 快照 */
    public synchronized void resetAndCaptureCurrent() {
        deleteAllSnapshots();
        captureCurrentSnapshot();
    }

    /**
     * 退回到 steps 个回合前（线性历史）：恢复目标回合快照的全表数据 + 文件，并删除目标之后的快照。
     * 必须在 TurnPipeline 的 turnLock 内调用。
     */
    public synchronized Map<String, Object> rollback(int steps) throws Exception {
        if (steps <= 0) throw new IllegalArgumentException("Rollback steps must be greater than 0");
        SaveState current = saveRepo.findById(TurnPipeline.SLOT)
                .orElseThrow(() -> new IllegalStateException("No save found; cannot roll back"));
        int currentTurn = SaveStateData.of(current).turnNo();
        int targetTurn = currentTurn - steps;
        if (targetTurn < 0) {
            throw new IllegalArgumentException("Cannot roll back below turn 0 (current turn " + currentTurn + ", requested steps " + steps + ")");
        }
        Path targetDir = snapshotsRoot().resolve(String.format("turn-%04d", targetTurn));
        if (!Files.isDirectory(targetDir)) {
            throw new IllegalArgumentException("Cannot roll back " + steps + " steps: snapshot for turn " + targetTurn + " is missing (available steps: " + availableSteps() + ")");
        }
        // 快照 v3 只保存运行时字段；恢复运行时表与静态同步/运行时覆盖必须处于同一事务，失败不得留下空占位状态
        Path scenarioDir = runtimePaths.activeScenarioDirOrNull();
        restoreRuntimeWithStaticSync(targetDir, scenarioDir, true);
        // 线性历史：删除被回退掉的后续快照，保留 target 及更早
        deleteSnapshotsAfter(targetTurn);
        SaveState restored = saveRepo.findById(TurnPipeline.SLOT).orElse(current);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("rolledBack", true);
        out.put("steps", steps);
        out.put("turnNo", SaveStateData.of(restored).turnNo());
        out.put("clock", Map.of("day", restored.getDay(), "hour", restored.getHour(), "minute", restored.getMinute()));
        SaveStateData restoredData = SaveStateData.of(restored);
        out.put("nodeOrd", restoredData.nodeOrd());
        out.put("ending", restoredData.ending());
        out.put("location", restoredData.locationOrDefault(restored.getLocationId()));
        out.put("availableSteps", availableSteps());
        return out;
    }

    public int availableSteps() {
        try {
            SaveState st = saveRepo.findById(TurnPipeline.SLOT).orElse(null);
            if (st == null) return 0;
            int current = SaveStateData.of(st).turnNo();
            int limit = Math.max(1, Math.min(maxSteps, 100));
            int avail = 0;
            for (int s = 1; s <= limit && current - s >= 0; s++) {
                if (!Files.isDirectory(snapshotsRoot().resolve(String.format("turn-%04d", current - s)))) break;
                avail = s;
            }
            return avail;
        } catch (Exception e) {
            return 0;
        }
    }

    public Map<String, Object> info() {
        SaveState st = saveRepo.findById(TurnPipeline.SLOT).orElse(null);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("currentTurn", st == null ? 0 : SaveStateData.of(st).turnNo());
        out.put("availableSteps", availableSteps());
        out.put("maxSteps", Math.max(1, Math.min(maxSteps, 100)));
        List<Integer> turns = snapshotTurns();
        out.put("snapshots", turns);
        return out;
    }

    // ================= 剧本级存档包（切出保存 / 切入恢复）=================

    public boolean hasPlayState(Path dir) {
        return dir != null && Files.isRegularFile(dir.resolve("save_state.json"));
    }

    /**
     * 把当前运行时状态导出到剧本自己的 saves/current 存档包（运行时表 + secrets + audit；静态表不进入存档包）。
     * 与回合快照不同：导出失败必须抛出，让切换剧本中止，不能静默丢进度。
     */
    public synchronized void exportPlayState(Path targetDir) throws Exception {
        SaveState st = saveRepo.findById(TurnPipeline.SLOT)
                .orElseThrow(() -> new IllegalStateException("No save found; cannot export the current scenario progress"));
        Path target = targetDir.toAbsolutePath().normalize();
        Path parent = target.getParent();
        if (parent == null) throw new IllegalArgumentException("Invalid save directory: " + targetDir);
        Files.createDirectories(parent);
        Path tmp = parent.resolve("." + target.getFileName() + "-tmp-" + UUID.randomUUID());
        Path backup = parent.resolve("." + target.getFileName() + "-old-" + UUID.randomUUID());
        Files.createDirectories(tmp);
        boolean hadTarget = Files.exists(target);
        try {
            writeSnapshot(tmp, st, SaveStateData.of(st).turnNo());
            copyIfDir(runtimePaths.secretsDir(), tmp.resolve("secrets"));
            copyIfDir(runtimePaths.auditDir().resolve("prompts"), tmp.resolve("audit/prompts"));
            if (hadTarget) Files.move(target, backup);
            try {
                try {
                    Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE);
                } catch (Exception e) {
                    Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (Exception moveErr) {
                deleteTree(target);
                if (hadTarget && Files.exists(backup)) {
                    try { Files.move(backup, target, StandardCopyOption.REPLACE_EXISTING); } catch (Exception ignored) { }
                }
                throw moveErr;
            }
            if (hadTarget) deleteTree(backup);
        } catch (Exception e) {
            deleteTree(tmp);
            if (hadTarget && Files.exists(backup) && !Files.exists(target)) {
                try { Files.move(backup, target, StandardCopyOption.REPLACE_EXISTING); } catch (Exception ignored) { }
            }
            throw e;
        }
    }

    void validateSnapshotSchemaVersion(Path dir) {
        snapshotStore.readSchemaVersion(dir);
    }

    static void normalizeMemoryDefaults(Memory m) {
        SnapshotMigration.normalizeMemoryDefaults(m);
    }

    /**
     * 从剧本自己的 saves/current 存档包恢复运行时表 + secrets + audit + 静态同步 + 运行时覆盖。
     * 必须传入当前剧本目录；数据库恢复与静态重建同一事务，避免 v3 快照的空静态占位状态被提交。
     */
    public synchronized void importPlayState(Path sourceDir, Path scenarioDir) throws Exception {
        if (!hasPlayState(sourceDir)) throw new IllegalArgumentException("Save bundle does not exist or is incomplete: " + sourceDir);
        Path src = sourceDir.toAbsolutePath().normalize();
        restoreRuntimeWithStaticSync(src, scenarioDir, true);
    }

    /** 恢复运行时表、文件（可选）、静态同步与运行时覆盖，整个数据库变更处于同一事务。 */
    private void restoreRuntimeWithStaticSync(Path dir, Path scenarioDir, boolean restoreFilesFirst) throws Exception {
        TransactionTemplate tt = new TransactionTemplate(txManager);
        tt.executeWithoutResult(status -> {
            try {
                restoreDatabase(dir);
                if (restoreFilesFirst) restoreFiles(dir);
                if (scenarioDir == null || !Files.isRegularFile(scenarioDir.resolve("scenario.json"))) {
                    throw new IllegalStateException("Scenario directory is unavailable during snapshot restore");
                }
                scenarioLoader.syncStaticFrom(scenarioDir);
                playerCardOverrideService.applyActiveOverrides();
            } catch (RuntimeException e) {
                throw e;
            } catch (Exception e) {
                throw new IllegalStateException("Failed to restore snapshot: " + e.getMessage(), e);
            }
        });
    }

    // ================= 数据库导出 =================

    /** 运行时表；静态表（arc_nodes/world_facts/templates/text_blocks/memberships/org_knowledge）不复制 */
    private void writeSnapshot(Path dir, SaveState st, int turnNo) throws Exception {
        SnapshotTableData tables = new SnapshotTableData(
                saveRepo.findAll(),
                actorRepo.findAll(),
                eventRepo.findAll(),
                eventActorRepo.findAll(),
                memoryRepo.findAll(),
                attitudeRepo.findAll(),
                beliefRepo.findAll(),
                arcRepo.findAll(),
                arcClueRepo.findAll(),
                threadRepo.findAll());
        snapshotStore.write(dir, tables, buildMeta(st, turnNo));
    }

    /** 存档/快照 JSON 格式版本：旧快照缺失该字段按 1 处理，读取时做兼容与版本上限校验。 */
    public static final int SNAPSHOT_SCHEMA_VERSION = SnapshotMigration.CURRENT_VERSION;

    private Map<String, Object> buildMeta(SaveState st, int turnNo) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("schemaVersion", SNAPSHOT_SCHEMA_VERSION);
        meta.put("turnNo", turnNo);
        meta.put("day", st.getDay());
        meta.put("hour", st.getHour());
        meta.put("minute", st.getMinute());
        meta.put("ending", SaveStateData.of(st).ending());
        meta.put("createdAt", Instant.now().toString());
        return meta;
    }

    // ================= 数据库恢复 =================

    private void restoreDatabase(Path dir) throws Exception {
        int snapshotVersion = snapshotStore.readSchemaVersion(dir);
        SnapshotTableData tables = snapshotStore.read(dir, snapshotVersion);
        List<SaveState> states = tables.saveStates();
        List<Actor> actors = tables.actors();
        List<Event> events = tables.events();
        List<EventActor> eventActors = tables.eventActors();
        List<Memory> memories = tables.memories();
        List<Attitude> attitudes = tables.attitudes();
        List<Belief> beliefs = tables.beliefs();
        List<Arc> arcs = tables.arcs();
        List<ArcClue> arcClues = tables.arcClues();
        List<ThreadItem> threads = tables.threads();
        if (states.isEmpty()) throw new IllegalStateException("Snapshot is missing save_state");

        for (Actor a : actors) a.setVersion(null);
        for (SaveState s : states) s.setVersion(null);

        // 只替换运行时表；静态表由外层恢复流程在同一事务里同步维护
        {
            eventActorRepo.deleteAll();
            memoryRepo.deleteAll();
            attitudeRepo.deleteAll();
            beliefRepo.deleteAll();
            eventRepo.deleteAll();
            arcClueRepo.deleteAll();
            arcRepo.deleteAll();
            threadRepo.deleteAll();
            actorRepo.deleteAll();
            eventRepo.flush();

            actorRepo.saveAll(actors);
            eventRepo.saveAll(events);
            eventActorRepo.saveAll(eventActors);
            memoryRepo.saveAll(memories);
            attitudeRepo.saveAll(attitudes);
            beliefRepo.saveAll(beliefs);
            arcRepo.saveAll(arcs);
            arcClueRepo.saveAll(arcClues);
            threadRepo.saveAll(threads);

            SaveState snap = states.get(0);
            SaveState cur = saveRepo.findById(snap.getSlot()).orElseGet(() -> SaveState.builder().slot(snap.getSlot()).build());
            cur.setDay(snap.getDay());
            cur.setHour(snap.getHour());
            cur.setMinute(snap.getMinute());
            cur.setLocationId(snap.getLocationId());
            cur.setPlayerId(snap.getPlayerId());
            cur.setChapter(snap.getChapter());
            cur.setData(snap.getData());
            cur.setUpdatedAt(snap.getUpdatedAt() == null ? Instant.now() : snap.getUpdatedAt());
            saveRepo.save(cur);
        }
        log.info("回合快照数据库恢复完成：{}", dir.getFileName());
    }

    // ================= 文件导出/恢复 =================

    private void copyIfDir(Path src, Path dst) throws Exception {
        if (src == null || !Files.isDirectory(src)) return;
        copyTree(src, dst);
    }

    private void restoreFiles(Path snapshotDir) throws Exception {
        replaceDirectory(runtimePaths.secretsDir(), snapshotDir.resolve("secrets"));
        Path prompts = runtimePaths.auditDir().resolve("prompts");
        replaceDirectory(prompts, snapshotDir.resolve("audit/prompts"));
    }

    private void replaceDirectory(Path dest, Path src) throws Exception {
        Path abs = dest.toAbsolutePath().normalize();
        deleteTree(abs);
        if (src != null && Files.isDirectory(src)) {
            copyTree(src, abs);
        }
    }

    private void copyTree(Path src, Path dst) throws Exception {
        Path base = src.toAbsolutePath().normalize();
        try (Stream<Path> walk = Files.walk(base)) {
            for (Path p : walk.sorted().toList()) {
                Path target = dst.resolve(base.relativize(p).toString());
                if (Files.isDirectory(p)) {
                    Files.createDirectories(target);
                } else {
                    Files.createDirectories(target.getParent());
                    Files.copy(p, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    // ================= 快照目录管理 =================

    private Path snapshotsRoot() {
        return runtimePaths.snapshotsDir();
    }

    private void pruneOldSnapshots() {
        List<Integer> turns = snapshotTurns();
        int keep = Math.max(1, Math.min(maxSteps, 100)) + 1; // 保留当前+最近 maxSteps 个历史状态
        if (turns.size() <= keep) return;
        int removeCount = turns.size() - keep;
        for (int i = 0; i < removeCount; i++) {
            deleteTree(snapshotsRoot().resolve(String.format("turn-%04d", turns.get(i))));
        }
    }

    private void deleteSnapshotsAfter(int turn) {
        for (int t : snapshotTurns()) {
            if (t > turn) deleteTree(snapshotsRoot().resolve(String.format("turn-%04d", t)));
        }
    }

    private void deleteAllSnapshots() {
        Path root = snapshotsRoot();
        if (!Files.isDirectory(root)) return;
        try (Stream<Path> list = Files.list(root)) {
            for (Path p : list.toList()) {
                String name = p.getFileName().toString();
                if (name.startsWith("turn-") || name.startsWith(".turn-")) deleteTree(p);
            }
        } catch (Exception e) {
            log.warn("清理快照目录失败：{}", e.getMessage());
        }
    }

    private List<Integer> snapshotTurns() {
        List<Integer> out = new ArrayList<>();
        Path root = snapshotsRoot();
        if (!Files.isDirectory(root)) return out;
        try (Stream<Path> list = Files.list(root)) {
            for (Path p : list.toList()) {
                if (!Files.isDirectory(p)) continue;
                Matcher m = TURN_DIR.matcher(p.getFileName().toString());
                if (m.matches()) {
                    try { out.add(Integer.parseInt(m.group(1))); } catch (Exception ignored) { }
                }
            }
        } catch (Exception e) {
            log.warn("读取快照目录失败：{}", e.getMessage());
        }
        out.sort(Comparator.naturalOrder());
        return out;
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
