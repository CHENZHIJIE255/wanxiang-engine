package com.wanxiang.engine.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** SaveSlotStore 的文件系统适配器：沿用既有存档槽目录布局、元信息兼容与 zip 安全校验。 */
@Slf4j
@Component
@RequiredArgsConstructor
class FileSaveSlotStore implements SaveSlotStore {

    private static final int MAX_ARCHIVE_FILES = 500;
    private static final long MAX_EXPANDED_ARCHIVE_BYTES = 50L * 1024 * 1024;

    private final ObjectMapper om;

    @Override
    public boolean exists(Path path) {
        return path != null && Files.exists(path);
    }

    @Override
    public boolean isDirectory(Path path) {
        return path != null && Files.isDirectory(path);
    }

    @Override
    public boolean isRegularFile(Path path) {
        return path != null && Files.isRegularFile(path);
    }

    @Override
    public List<Path> listDirectories(Path root) throws Exception {
        if (root == null || !Files.isDirectory(root)) return List.of();
        try (Stream<Path> dirs = Files.list(root)) {
            return dirs.filter(Files::isDirectory).toList();
        }
    }

    @Override
    public void createDirectories(Path path) throws Exception {
        Files.createDirectories(path);
    }

    @Override
    public void move(Path source, Path target) throws Exception {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception e) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    @Override
    public void deleteTree(Path path) {
        if (path == null || !Files.exists(path)) return;
        try (Stream<Path> walk = Files.walk(path)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try { Files.deleteIfExists(p); } catch (Exception ignored) { }
            });
        } catch (Exception ignored) { }
    }

    @Override
    public Map<String, Object> readSlotMeta(Path dir, String slotId) {
        Path f = dir.resolve("slot.json");
        try {
            if (Files.isRegularFile(f)) {
                Map<String, Object> meta = om.readValue(f.toFile(), new TypeReference<Map<String, Object>>() {});
                if (meta == null) meta = new LinkedHashMap<>();
                meta.put("id", slotId);
                if (meta.get("name") == null || String.valueOf(meta.get("name")).isBlank()) meta.put("name", slotId);
                return migrateSlotMeta(meta);
            }
            Path legacyMeta = dir.resolve("meta.json");
            if (!Files.isRegularFile(legacyMeta)) return null;
            Map<String, Object> old = om.readValue(legacyMeta.toFile(), new TypeReference<Map<String, Object>>() {});
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("formatVersion", 0);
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
            return migrateSlotMeta(meta);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            log.warn("读取存档槽元信息失败（{}）：{}", slotId, e.getMessage());
            return null;
        }
    }

    /** 存档槽元信息代际迁移：缺失/0 视为 v0 旧格式并升级到当前版本；未来版本显式拒绝。 */
    private static Map<String, Object> migrateSlotMeta(Map<String, Object> meta) {
        Object raw = meta.get("formatVersion");
        int version = raw instanceof Number n ? n.intValue() : 0;
        if (version > SaveSlotStore.CURRENT_FORMAT_VERSION) {
            throw new IllegalArgumentException("Unsupported save slot formatVersion " + version
                    + " (max supported: " + SaveSlotStore.CURRENT_FORMAT_VERSION + ")");
        }
        if (version < SaveSlotStore.CURRENT_FORMAT_VERSION) {
            meta.put("formatVersion", SaveSlotStore.CURRENT_FORMAT_VERSION);
        }
        return meta;
    }

    @Override
    public void writeSlotMeta(Path dir, Map<String, Object> meta) throws Exception {
        Map<String, Object> out = meta == null ? null : new LinkedHashMap<>(meta);
        if (out != null) {
            Object raw = out.get("formatVersion");
            int version = raw instanceof Number n ? n.intValue() : 0;
            if (version > SaveSlotStore.CURRENT_FORMAT_VERSION) {
                throw new IllegalArgumentException("Unsupported save slot formatVersion " + version);
            }
            out.put("formatVersion", SaveSlotStore.CURRENT_FORMAT_VERSION);
        }
        Path file = dir.resolve("slot.json");
        Files.writeString(file, om.writerWithDefaultPrettyPrinter().writeValueAsString(out), StandardCharsets.UTF_8);
    }

    @Override
    public Map<String, Object> readBundleMeta(Path dir) {
        Map<String, Object> out = new LinkedHashMap<>();
        Path metaFile = dir.resolve("meta.json");
        if (!Files.isRegularFile(metaFile)) return out;
        try {
            Map<String, Object> m = om.readValue(metaFile.toFile(), new TypeReference<Map<String, Object>>() {});
            if (m != null) out.putAll(m);
        } catch (Exception ignored) { }
        return out;
    }

    @Override
    public byte[] exportZip(Path dir) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(bos, StandardCharsets.UTF_8);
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
        return bos.toByteArray();
    }

    @Override
    public void extractImportZip(byte[] bytes, Path target) throws Exception {
        Path base = target.toAbsolutePath().normalize();
        Files.createDirectories(base);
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
                Path out = base.resolve(name).normalize();
                if (!out.startsWith(base)) throw new IllegalArgumentException("Invalid path in save archive: " + name);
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
                        if (total > MAX_EXPANDED_ARCHIVE_BYTES) {
                            throw new IllegalArgumentException("Save archive expands beyond the 50MB limit");
                        }
                        os.write(buf, 0, n);
                    }
                }
            }
        }
    }
}
