package com.wanxiang.engine.service.scenario;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import lombok.extern.slf4j.Slf4j;

/** ScenarioPackageStore 的文件系统适配器：沿用既有剧本包目录布局与 zip 安全校验。 */
@Component
@RequiredArgsConstructor
@Slf4j
class FileScenarioPackageStore implements ScenarioPackageStore {

    private static final long MAX_UNCOMPRESSED_BYTES = 100L * 1024 * 1024;
    private static final int MAX_ENTRIES = 2000;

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
    public boolean isScenarioDirectory(Path dir) {
        return dir != null && Files.isRegularFile(dir.resolve("scenario.json"));
    }

    @Override
    public List<Path> listDirectories(Path dir) throws Exception {
        if (dir == null || !Files.isDirectory(dir)) return List.of();
        try (Stream<Path> list = Files.list(dir)) {
            return list.filter(Files::isDirectory).toList();
        }
    }

    @Override
    public void createDirectories(Path dir) throws Exception {
        Files.createDirectories(dir);
    }

    @Override
    public void move(Path source, Path target) throws Exception {
        Files.move(source, target);
    }

    @Override
    public void deleteTree(Path path) {
        deleteTreeStatic(path);
    }

    @Override
    public byte[] zipDirectory(Path root) throws Exception {
        return zipDirectoryStatic(root);
    }

    @Override
    public void extractZip(byte[] bytes, Path target) throws Exception {
        extractZipStatic(bytes, target);
    }

    @Override
    public Path findScenarioRoot(Path temp) throws Exception {
        return findScenarioRootStatic(temp);
    }

    @Override
    public Map<String, Object> readJsonMap(Path file) throws Exception {
        return om.readValue(file.toFile(), new TypeReference<Map<String, Object>>() {});
    }

    /** 把剧本目录打包成 zip（相对路径，UTF-8 文件名） */
    static byte[] zipDirectoryStatic(Path root) throws Exception {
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

    /** 安全解压：拒绝 ../、绝对路径、盘符路径、超大文件与过多条目 */
    static void extractZipStatic(byte[] bytes, Path target) throws Exception {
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
                try (OutputStream os = Files.newOutputStream(out)) {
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
    static Path findScenarioRootStatic(Path temp) throws Exception {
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

    static void deleteTreeStatic(Path path) {
        if (path == null || !Files.exists(path)) return;
        try (Stream<Path> walk = Files.walk(path)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try { Files.deleteIfExists(p); } catch (Exception ignored) {
                    log.warn("删除剧本包路径失败：{}（{}）", p, ignored.getMessage());
                }
            });
        } catch (Exception ignored) {
            log.warn("遍历剧本包待删除目录失败：{}（{}）", path, ignored.getMessage());
        }
        if (Files.exists(path)) log.warn("剧本包目录删除后仍存在：{}", path);
    }
}
