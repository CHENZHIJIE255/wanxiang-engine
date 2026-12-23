package com.wanxiang.engine.service.scenario;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.repo.ArcNodeRepo;
import com.wanxiang.engine.scenario.ScenarioManifest;
import com.wanxiang.engine.scenario.ScenarioPackage;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.turn.TurnPipeline;
import com.wanxiang.engine.service.turn.TurnSnapshotService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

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
    private static final long MAX_UNCOMPRESSED_BYTES = 100L * 1024 * 1024;
    private static final int MAX_ENTRIES = 2000;

    private final ObjectMapper om;
    private final ScenarioLoader scenarioLoader;
    private final ScenarioPromptService scenarioPromptService;
    private final TurnPipeline turnPipeline;
    private final TurnSnapshotService turnSnapshotService;
    private final ScenarioRuntimePaths runtimePaths;
    private final ActorReader actorReader;
    private final ArcNodeRepo arcNodeRepo;

    public String exportFilename() {
        return exportFilename(runtimePaths.activeScenarioId());
    }

    public String exportFilename(String id) {
        try {
            Path dir = resolveExportDir(id);
            ScenarioManifest man = ScenarioPackage.readManifest(dir, om);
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
        if (!Files.isDirectory(abs)) throw new IllegalArgumentException("Scenario directory does not exist: " + abs);
        return zipDirectory(abs);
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
        if (!Files.isRegularFile(abs.resolve("scenario.json"))) throw new IllegalArgumentException("Scenario does not exist: " + id);
        return abs;
    }

    /** 把剧本目录打包成 zip（相对路径，UTF-8 文件名） */
    static byte[] zipDirectory(Path root) throws Exception {
        Path base = root.toAbsolutePath().normalize();
        List<Path> files;
        try (Stream<Path> walk = Files.walk(base)) {
            files = walk.filter(Files::isRegularFile)
                    .filter(p -> {
                        String rel = base.relativize(p).toString().replace('\\', '/');
                        for (String part : rel.split("/")) if (part.startsWith(".")) return false;
                        return true;
                    })
                    .sorted(Comparator.comparing(p -> base.relativize(p).toString()))
                    .toList();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
            for (Path f : files) {
                String name = base.relativize(f).toString().replace('\\', '/');
                zos.putNextEntry(new ZipEntry(name));
                Files.copy(f, zos);
                zos.closeEntry();
            }
        }
        return out.toByteArray();
    }

    /**
     * 非破坏性导入：把 zip 校验后加入剧本库，自动生成不冲突的目录 ID。
     * 不切换活动剧本，不触碰数据库或任何剧本的运行时存档。
     */
    public Map<String, Object> importAsNew(byte[] bytes) throws Exception {
        if (bytes == null || bytes.length == 0) throw new IllegalArgumentException("Uploaded zip is empty");
        if (bytes.length > MAX_ARCHIVE_BYTES) throw new IllegalArgumentException("Zip exceeds the 20MB limit");
        Path libraryRoot = runtimePaths.scenariosRoot();
        Files.createDirectories(libraryRoot);
        Path temp = libraryRoot.resolve(".import-" + UUID.randomUUID());
        Files.createDirectories(temp);
        try {
            extractZip(bytes, temp);
            Path root = findScenarioRoot(temp);
            String name = validateScenario(root, om);
            ScenarioManifest manifest = ScenarioPackage.readManifest(root, om);
            String rawId = manifest.getScenarioId() == null ? "" : manifest.getScenarioId();
            if (rawId.isBlank() && root.getFileName() != null) rawId = root.getFileName().toString();
            String baseId = ScenarioRuntimePaths.sanitizeId(rawId);

            return turnPipeline.withTurnLock(() -> {
                String id = baseId;
                int suffix = 2;
                while (Files.exists(runtimePaths.scenarioDir(id)) || Files.exists(runtimePaths.perScenarioDir(id))) {
                    id = baseId + "-" + suffix++;
                }
                Path target = runtimePaths.scenarioDir(id);
                Files.move(root, target);
                Map<String, Object> res = new LinkedHashMap<>();
                res.put("imported", true);
                res.put("mode", "new");
                res.put("id", id);
                res.put("scenario", name);
                log.info("剧本已导入剧本库：{}（{}）", id, name);
                return res;
            });
        } finally {
            deleteTree(temp);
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
        Files.createDirectories(parent);
        Path temp = parent.resolve(".import-" + UUID.randomUUID());
        Files.createDirectories(temp);
        try {
            extractZip(bytes, temp);
            Path root = findScenarioRoot(temp);
            String scenarioName = validateScenario(root, om);

            return turnPipeline.withTurnLock(() -> {
                Path backup = parent.resolve("." + current.getFileName() + "-backup-" + System.currentTimeMillis());
                boolean hadCurrent = Files.exists(current);
                if (hadCurrent) Files.move(current, backup);
                try {
                    Files.move(root, current);
                    scenarioLoader.reloadFrom(current);
                    runtimePaths.setActive(activeId, current);
                    scenarioPromptService.reload();
                    // 清理上一局的秘密运行时文件、prompt 审计与回滚快照，避免残留
                    turnPipeline.resetRuntimeArtifacts();
                    turnPipeline.resetSnapshotsAndCaptureCurrent();
                    turnSnapshotService.exportPlayState(runtimePaths.playStateDir());
                    if (hadCurrent) deleteTree(backup);
                    Map<String, Object> res = new LinkedHashMap<>();
                    res.put("imported", true);
                    res.put("mode", "replace");
                    res.put("id", activeId);
                    res.put("scenario", scenarioName);
                    res.put("actors", actorReader.count());
                    res.put("nodes", arcNodeRepo.count());
                    log.info("当前剧本已替换：{}（{}，{} 个角色，{} 个节点）", scenarioName, activeId, actorReader.count(), arcNodeRepo.count());
                    return res;
                } catch (Exception e) {
                    try {
                        if (Files.exists(current)) deleteTree(current);
                        if (hadCurrent && Files.exists(backup)) Files.move(backup, current);
                    } catch (Exception restoreErr) {
                        log.error("恢复导入前剧本目录失败：{}", restoreErr.getMessage());
                    }
                    throw e;
                }
            });
        } finally {
            deleteTree(temp);
        }
    }

    /** 安全解压：拒绝 ../、绝对路径、盘符路径、超大文件与过多条目 */
    static void extractZip(byte[] bytes, Path target) throws Exception {
        Path base = target.toAbsolutePath().normalize();
        Files.createDirectories(base);
        int entries = 0;
        long total = 0;
        byte[] buf = new byte[8192];
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(bytes), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (++entries > MAX_ENTRIES) throw new IllegalArgumentException("Zip contains too many entries (limit " + MAX_ENTRIES + ")");
                String raw = entry.getName().replace('\\', '/');
                if (raw.isBlank() || raw.startsWith("__MACOSX/") || raw.endsWith("/.DS_Store") || raw.equals(".DS_Store")) continue;
                if (raw.startsWith("/") || raw.matches("^[A-Za-z]:.*") || raw.equals("..") || raw.startsWith("../")
                        || raw.contains("/../") || raw.contains("/..")) {
                    throw new IllegalArgumentException("Zip contains an invalid path: " + entry.getName());
                }
                Path out = base.resolve(raw).normalize();
                if (!out.startsWith(base)) throw new IllegalArgumentException("Zip contains an out-of-bounds path: " + entry.getName());
                if (entry.isDirectory()) {
                    Files.createDirectories(out);
                    continue;
                }
                Files.createDirectories(out.getParent());
                if (entry.getSize() > MAX_UNCOMPRESSED_BYTES) throw new IllegalArgumentException("Zip entry is too large: " + entry.getName());
                try (java.io.OutputStream os = Files.newOutputStream(out)) {
                    int n;
                    while ((n = zis.read(buf)) > 0) {
                        total += n;
                        if (total > MAX_UNCOMPRESSED_BYTES) throw new IllegalArgumentException("Uncompressed zip exceeds the 100MB limit");
                        os.write(buf, 0, n);
                    }
                }
            }
        }
    }

    /** 支持 scenario.json 在 zip 根目录，或包在唯一一层顶级目录中 */
    static Path findScenarioRoot(Path temp) throws Exception {
        if (Files.exists(temp.resolve("scenario.json"))) return temp;
        List<Path> dirs = new ArrayList<>();
        try (Stream<Path> list = Files.list(temp)) {
            list.filter(Files::isDirectory)
                    .filter(p -> !p.getFileName().toString().equals("__MACOSX"))
                    .forEach(dirs::add);
        }
        if (dirs.size() == 1 && Files.exists(dirs.get(0).resolve("scenario.json"))) return dirs.get(0);
        throw new IllegalArgumentException("scenario.json not found in zip (root or single top-level folder is supported)");
    }

    /** 导入前完整性校验：使用统一的 ScenarioValidator（入口/引用/ID 唯一性/字段长度/路径） */
    static String validateScenario(Path root, ObjectMapper om) throws Exception {
        List<String> errors = ScenarioValidator.validate(root, om);
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException(String.join("; ", errors));
        }
        ScenarioManifest manifest = ScenarioPackage.readManifest(root, om);
        String name = manifest.getName() == null ? "" : manifest.getName();
        return name.isBlank() ? "未命名剧本" : name;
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
