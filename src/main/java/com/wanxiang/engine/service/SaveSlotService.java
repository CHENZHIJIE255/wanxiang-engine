package com.wanxiang.engine.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.entity.SaveState;
import com.wanxiang.engine.repo.SaveRepo;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import com.wanxiang.engine.service.state.SaveStateData;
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
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * 剧本内命名存档槽（多存档）：
 * - 每个存档槽是 <runtime>/<scenarioId>/saves/slots/<slotId>/ 下的一份完整运行时存档包；
 * - 不影响原有 saves/current 自动存档；
 * - 读取存档槽会替换当前运行时状态、重新同步静态剧本并重置回滚基线；
 * - 草稿试玩（preview_*）期间禁用，避免写入临时运行时目录。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SaveSlotService {

    private static final Pattern SLOT_ID = Pattern.compile("^s_[A-Za-z0-9_]{4,64}$");
    private static final int NAME_MAX = 60;
    private static final long MAX_ARCHIVE_BYTES = 50L * 1024 * 1024;
    private static final int MAX_ARCHIVE_FILES = 500;

    private final ScenarioRuntimePaths runtimePaths;
    private final TurnSnapshotService turnSnapshotService;
    private final TurnPipeline turnPipeline;
    private final SaveRepo saveRepo;
    private final LocalLogService localLogService;
    private final ObjectMapper om;

    public Map<String, Object> list() {
        String activeId = runtimePaths.activeScenarioId();
        boolean preview = activeId != null && runtimePaths.isPreviewRuntimeId(activeId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("scenarioId", activeId == null ? "" : activeId);
        out.put("preview", preview);
        List<Map<String, Object>> slots = new ArrayList<>();
        if (activeId != null && !preview && runtimePaths.isValidId(activeId)) {
            Path root = slotsRoot(activeId);
            if (Files.isDirectory(root)) {
                try (Stream<Path> dirs = Files.list(root)) {
                    for (Path dir : dirs.filter(Files::isDirectory).toList()) {
                        String slotId = dir.getFileName().toString();
                        if (!SLOT_ID.matcher(slotId).matches()) continue;
                        if (!turnSnapshotService.hasPlayState(dir)) continue;
                        Map<String, Object> meta = readSlotMeta(dir, slotId);
                        if (meta != null) slots.add(meta);
                    }
                } catch (Exception e) {
                    log.warn("读取存档槽列表失败：{}", e.getMessage());
                }
            }
            slots.sort(Comparator
                    .comparing((Map<String, Object> m) -> String.valueOf(m.getOrDefault("updatedAt", ""))).reversed()
                    .thenComparing(m -> String.valueOf(m.get("id"))));
        }
        SaveState st = saveRepo.findById(TurnPipeline.SLOT).orElse(null);
        if (st != null) {
            Map<String, Object> current = new LinkedHashMap<>();
            SaveStateData data = SaveStateData.of(st);
            current.put("turnNo", data.turnNo());
            current.put("day", st.getDay());
            current.put("hour", st.getHour());
            current.put("minute", st.getMinute());
            current.put("ending", data.ending());
            out.put("current", current);
        }
        out.put("slots", slots);
        return out;
    }

    public Map<String, Object> create(Map<String, Object> req) throws Exception {
        Map<String, Object> body = req == null ? Map.of() : req;
        return turnPipeline.withTurnLock(() -> {
            String activeId = requireActiveScenario();
            SaveState st = saveRepo.findById(TurnPipeline.SLOT)
                    .orElseThrow(() -> new IllegalStateException("No save found; start a scenario before saving"));
            int turnNo = SaveStateData.of(st).turnNo();
            String name = body.get("name") == null ? "" : String.valueOf(body.get("name")).trim();
            if (name.isEmpty()) name = "Save " + turnNo;
            if (name.length() > NAME_MAX) {
                throw new IllegalArgumentException("Save name must be at most " + NAME_MAX + " characters");
            }
            String slotId = newSlotId();
            Path slotDir = slotDir(activeId, slotId);
            Files.createDirectories(slotDir.getParent());
            turnSnapshotService.exportPlayState(slotDir);

            String now = Instant.now().toString();
            Map<String, Object> meta = buildSlotMeta(slotId, name, activeId, st, now, now);
            writeJson(slotDir.resolve("slot.json"), meta);
            localLogService.activity("save", "slot_create", Map.of(
                    "scenarioId", activeId, "slotId", slotId, "name", name, "turnNo", turnNo));
            return meta;
        });
    }

    public Map<String, Object> rename(String slotId, Map<String, Object> req) throws Exception {
        Map<String, Object> body = req == null ? Map.of() : req;
        return turnPipeline.withTurnLock(() -> {
            String activeId = requireActiveScenario();
            Path dir = requireSlotDir(activeId, slotId);
            String name = body.get("name") == null ? "" : String.valueOf(body.get("name")).trim();
            if (name.isEmpty()) throw new IllegalArgumentException("name is required");
            if (name.length() > NAME_MAX) {
                throw new IllegalArgumentException("Save name must be at most " + NAME_MAX + " characters");
            }
            Map<String, Object> meta = readSlotMeta(dir, slotId);
            if (meta == null) meta = new LinkedHashMap<>();
            meta.put("id", slotId);
            meta.put("name", name);
            meta.put("scenarioId", activeId);
            String now = Instant.now().toString();
            if (!meta.containsKey("createdAt") || meta.get("createdAt") == null) meta.put("createdAt", now);
            meta.put("updatedAt", now);
            writeJson(dir.resolve("slot.json"), meta);
            localLogService.activity("save", "slot_rename", Map.of(
                    "scenarioId", activeId, "slotId", slotId, "name", name));
            return meta;
        });
    }

    public Map<String, Object> overwrite(String slotId) throws Exception {
        return turnPipeline.withTurnLock(() -> {
            String activeId = requireActiveScenario();
            Path dir = requireSlotDir(activeId, slotId);
            SaveState st = saveRepo.findById(TurnPipeline.SLOT)
                    .orElseThrow(() -> new IllegalStateException("No save found; start a scenario before saving"));
            Map<String, Object> old = readSlotMeta(dir, slotId);
            String name = old == null || old.get("name") == null ? "Save " + SaveStateData.of(st).turnNo() : String.valueOf(old.get("name"));
            String createdAt = old == null || old.get("createdAt") == null ? Instant.now().toString() : String.valueOf(old.get("createdAt"));
            turnSnapshotService.exportPlayState(dir);
            Map<String, Object> meta = buildSlotMeta(slotId, name, activeId, st, createdAt, Instant.now().toString());
            writeJson(dir.resolve("slot.json"), meta);
            localLogService.activity("save", "slot_overwrite", Map.of(
                    "scenarioId", activeId, "slotId", slotId, "name", name, "turnNo", SaveStateData.of(st).turnNo()));
            return meta;
        });
    }

    /** 导出单个存档槽为 zip 文件（包含 slot.json 与完整运行时存档包） */
    public byte[] exportZip(String slotId) throws Exception {
        String activeId = requireActiveScenario();
        Path dir = requireSlotDir(activeId, slotId);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(bos);
             Stream<Path> walk = Files.walk(dir)) {
            for (Path p : walk.sorted().toList()) {
                if (p.equals(dir) || Files.isDirectory(p)) continue;
                String rel = dir.relativize(p).toString().replace('\\', '/');
                if (rel.startsWith(".")) continue;
                zos.putNextEntry(new ZipEntry(rel));
                Files.copy(p, zos);
                zos.closeEntry();
            }
        }
        localLogService.activity("save", "slot_export", Map.of("scenarioId", activeId, "slotId", slotId));
        return bos.toByteArray();
    }

    /** 导入存档槽 zip：校验路径与存档包完整性后作为新存档槽加入当前剧本 */
    @SuppressWarnings("unchecked")
    public Map<String, Object> importZip(byte[] bytes, String originalFilename) throws Exception {
        return turnPipeline.withTurnLock(() -> {
            String activeId = requireActiveScenario();
            if (bytes == null || bytes.length == 0) throw new IllegalArgumentException("Save file is empty");
            if (bytes.length > MAX_ARCHIVE_BYTES) throw new IllegalArgumentException("Save file exceeds the 50MB limit");
            Path slots = slotsRoot(activeId);
            Files.createDirectories(slots);
            String slotId = newSlotId();
            Path temp = slots.resolve(".import-" + UUID.randomUUID());
            Files.createDirectories(temp);
            try {
                int count = 0;
                long total = 0;
                try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(bytes))) {
                    ZipEntry entry;
                    while ((entry = zis.getNextEntry()) != null) {
                        String name = entry.getName() == null ? "" : entry.getName().replace('\\', '/');
                        if (name.isEmpty()) continue;
                        if (name.startsWith("/") || name.startsWith(".") || name.contains("..") || name.matches("^[A-Za-z]:.*")) {
                            throw new IllegalArgumentException("Invalid path in save archive: " + name);
                        }
                        Path out = temp.resolve(name).normalize();
                        if (!out.startsWith(temp)) throw new IllegalArgumentException("Invalid path in save archive: " + name);
                        if (entry.isDirectory()) {
                            Files.createDirectories(out);
                            continue;
                        }
                        if (++count > MAX_ARCHIVE_FILES) throw new IllegalArgumentException("Too many files in save archive");
                        Files.createDirectories(out.getParent());
                        byte[] buf = new byte[8192];
                        int n;
                        try (var os = Files.newOutputStream(out)) {
                            while ((n = zis.read(buf)) > 0) {
                                total += n;
                                if (total > MAX_ARCHIVE_BYTES) throw new IllegalArgumentException("Save archive expands beyond the 50MB limit");
                                os.write(buf, 0, n);
                            }
                        }
                    }
                }
                if (!turnSnapshotService.hasPlayState(temp)) {
                    throw new IllegalArgumentException("Save archive is missing save_state.json");
                }
                Map<String, Object> imported = readSlotMeta(temp, "imported");
                Map<String, Object> bundleMeta = readBundleMeta(temp);
                String name = imported != null && imported.get("name") != null ? String.valueOf(imported.get("name")).trim() : "";
                if (name.isBlank() || "imported".equals(name)) {
                    name = originalFilename == null || originalFilename.isBlank() ? "Imported Save" : originalFilename.replaceAll("(?i)\\.zip$", "");
                }
                if (name.isBlank()) name = "Imported Save";
                if (name.length() > NAME_MAX) name = name.substring(0, NAME_MAX);
                String now = Instant.now().toString();
                Map<String, Object> meta = new LinkedHashMap<>();
                meta.put("id", slotId);
                meta.put("name", name);
                meta.put("scenarioId", activeId);
                for (String key : List.of("turnNo", "day", "hour", "minute", "ending", "location")) {
                    Object v = imported != null && imported.get(key) != null ? imported.get(key) : bundleMeta.get(key);
                    if (v != null) meta.put(key, v);
                }
                Object created = imported == null ? null : imported.get("createdAt");
                meta.put("createdAt", created == null || String.valueOf(created).isBlank() ? now : String.valueOf(created));
                meta.put("updatedAt", now);
                if (originalFilename != null && !originalFilename.isBlank()) {
                    meta.put("importedFrom", originalFilename.replaceAll("[\\r\\n\\\\/]", "_"));
                }
                writeJson(temp.resolve("slot.json"), meta);
                Path target = slotDir(activeId, slotId);
                try {
                    Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE);
                } catch (Exception e) {
                    Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
                }
                localLogService.activity("save", "slot_import", Map.of(
                        "scenarioId", activeId, "slotId", slotId, "name", name));
                return meta;
            } finally {
                if (Files.exists(temp)) deleteTree(temp);
            }
        });
    }

    public Map<String, Object> load(String slotId) throws Exception {
        return turnPipeline.withTurnLock(() -> {
            String activeId = requireActiveScenario();
            Path dir = slotDir(activeId, slotId);
            if (!SLOT_ID.matcher(slotId).matches() || !Files.isDirectory(dir) || !turnSnapshotService.hasPlayState(dir)) {
                throw new IllegalArgumentException("Save slot not found: " + slotId);
            }
            Path scenarioDir = runtimePaths.activeScenarioDirOrNull();
            if (scenarioDir == null || !Files.isRegularFile(scenarioDir.resolve("scenario.json"))) {
                throw new IllegalStateException("Active scenario directory is unavailable");
            }
            turnSnapshotService.importPlayState(dir, scenarioDir);
            // 读取存档槽后开启新的回滚基线，不跨分支保留旧回合快照
            turnSnapshotService.resetAndCaptureCurrent();
            turnSnapshotService.exportPlayState(runtimePaths.playStateDir(activeId));
            SaveState st = saveRepo.findById(TurnPipeline.SLOT)
                    .orElseThrow(() -> new IllegalStateException("Save slot restore did not produce a save state"));
            int turnNo = SaveStateData.of(st).turnNo();
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("loaded", true);
            out.put("slotId", slotId);
            out.put("turnNo", turnNo);
            out.put("day", st.getDay());
            out.put("hour", st.getHour());
            out.put("minute", st.getMinute());
            out.put("ending", SaveStateData.of(st).ending());
            localLogService.activity("save", "slot_load", Map.of(
                    "scenarioId", activeId, "slotId", slotId, "turnNo", turnNo));
            return out;
        });
    }

    public Map<String, Object> delete(String slotId) throws Exception {
        return turnPipeline.withTurnLock(() -> {
            String activeId = requireActiveScenario();
            if (!SLOT_ID.matcher(slotId).matches()) {
                throw new IllegalArgumentException("Save slot not found: " + slotId);
            }
            Path dir = slotDir(activeId, slotId);
            if (!Files.exists(dir)) throw new IllegalArgumentException("Save slot not found: " + slotId);
            deleteTree(dir);
            localLogService.activity("save", "slot_delete", Map.of("scenarioId", activeId, "slotId", slotId));
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("deleted", true);
            out.put("slotId", slotId);
            return out;
        });
    }

    private String newSlotId() {
        return "s_" + Long.toString(System.currentTimeMillis(), 36) + "_"
                + UUID.randomUUID().toString().replace("-", "").substring(0, 6);
    }

    private Path requireSlotDir(String activeId, String slotId) {
        if (slotId == null || !SLOT_ID.matcher(slotId).matches()) {
            throw new IllegalArgumentException("Save slot not found: " + slotId);
        }
        Path dir = slotDir(activeId, slotId);
        if (!Files.isDirectory(dir) || !turnSnapshotService.hasPlayState(dir)) {
            throw new IllegalArgumentException("Save slot not found: " + slotId);
        }
        return dir;
    }

    private Map<String, Object> buildSlotMeta(String slotId, String name, String scenarioId, SaveState st,
                                              String createdAt, String updatedAt) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("id", slotId);
        meta.put("name", name);
        meta.put("scenarioId", scenarioId);
        meta.put("turnNo", SaveStateData.of(st).turnNo());
        meta.put("day", st.getDay());
        meta.put("hour", st.getHour());
        meta.put("minute", st.getMinute());
        SaveStateData data = SaveStateData.of(st);
        meta.put("ending", data.ending());
        meta.put("location", data.locationOrDefault(st.getLocationId()));
        meta.put("createdAt", createdAt);
        meta.put("updatedAt", updatedAt);
        return meta;
    }

    private Map<String, Object> readBundleMeta(Path dir) {
        Map<String, Object> out = new LinkedHashMap<>();
        Path metaFile = dir.resolve("meta.json");
        if (!Files.isRegularFile(metaFile)) return out;
        try {
            Map<String, Object> m = om.readValue(metaFile.toFile(), new TypeReference<Map<String, Object>>() {});
            if (m != null) out.putAll(m);
        } catch (Exception ignored) { }
        return out;
    }

    private String requireActiveScenario() {
        String activeId = runtimePaths.activeScenarioId();
        if (activeId == null || activeId.isBlank()) {
            throw new IllegalStateException("No active scenario selected; open a scenario from the portal first");
        }
        if (runtimePaths.isPreviewRuntimeId(activeId)) {
            throw new IllegalArgumentException("Named save slots are unavailable during draft preview");
        }
        return activeId;
    }

    private Path slotsRoot(String scenarioId) {
        return runtimePaths.perScenarioDir(scenarioId).resolve("saves").resolve("slots");
    }

    private Path slotDir(String scenarioId, String slotId) {
        Path root = slotsRoot(scenarioId);
        Path dir = root.resolve(slotId).normalize();
        if (!dir.startsWith(root)) throw new IllegalArgumentException("Invalid save slot ID: " + slotId);
        return dir;
    }

    private Map<String, Object> readSlotMeta(Path dir, String slotId) {
        Path f = dir.resolve("slot.json");
        try {
            if (Files.isRegularFile(f)) {
                Map<String, Object> meta = om.readValue(f.toFile(), new TypeReference<Map<String, Object>>() {});
                if (meta == null) meta = new LinkedHashMap<>();
                meta.put("id", slotId);
                if (meta.get("name") == null || String.valueOf(meta.get("name")).isBlank()) meta.put("name", slotId);
                return meta;
            }
            Path legacyMeta = dir.resolve("meta.json");
            if (!Files.isRegularFile(legacyMeta)) return null;
            Map<String, Object> old = om.readValue(legacyMeta.toFile(), new TypeReference<Map<String, Object>>() {});
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("id", slotId);
            meta.put("name", slotId);
            if (old != null) {
                meta.put("turnNo", old.get("turnNo"));
                meta.put("day", old.get("day"));
                meta.put("hour", old.get("hour"));
                meta.put("minute", old.get("minute"));
                meta.put("ending", old.get("ending"));
                meta.put("createdAt", old.get("createdAt"));
                meta.put("updatedAt", old.get("createdAt"));
            }
            return meta;
        } catch (Exception e) {
            log.warn("读取存档槽元信息失败（{}）：{}", slotId, e.getMessage());
            return null;
        }
    }

    private void writeJson(Path file, Object value) throws Exception {
        Files.writeString(file, om.writerWithDefaultPrettyPrinter().writeValueAsString(value), StandardCharsets.UTF_8);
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
