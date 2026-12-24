package com.wanxiang.engine.service.store;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.nio.file.CopyOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/** FileStore 的本地文件系统适配器。 */
@Slf4j
@Component
public class LocalFileStore implements FileStore {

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
    public void createDirectories(Path path) throws Exception {
        Files.createDirectories(path);
    }

    @Override
    public List<Path> list(Path dir) throws Exception {
        if (dir == null || !Files.isDirectory(dir)) return List.of();
        try (Stream<Path> stream = Files.list(dir)) {
            return new ArrayList<>(stream.toList());
        }
    }

    @Override
    public List<Path> walk(Path root) throws Exception {
        if (root == null || !Files.exists(root)) return List.of();
        try (Stream<Path> stream = Files.walk(root)) {
            return new ArrayList<>(stream.toList());
        }
    }

    @Override
    public long size(Path path) throws Exception {
        return Files.size(path);
    }

    @Override
    public Instant lastModified(Path path) throws Exception {
        return Files.getLastModifiedTime(path).toInstant();
    }

    @Override
    public String readString(Path path) throws Exception {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Override
    public List<String> readAllLines(Path path) throws Exception {
        return Files.readAllLines(path, StandardCharsets.UTF_8);
    }

    @Override
    public byte[] readAllBytes(Path path) throws Exception {
        return Files.readAllBytes(path);
    }

    @Override
    public void writeString(Path path, String content) throws Exception {
        Files.writeString(path, content, StandardCharsets.UTF_8);
    }

    @Override
    public void writeBytes(Path path, byte[] content) throws Exception {
        Files.write(path, content);
    }

    @Override
    public void appendString(Path path, String content) throws Exception {
        Files.writeString(path, content, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    @Override
    public void copy(Path source, Path target, boolean replace) throws Exception {
        CopyOption[] options = replace
                ? new CopyOption[]{StandardCopyOption.REPLACE_EXISTING}
                : new CopyOption[0];
        Files.copy(source, target, options);
    }

    @Override
    public void copyTree(Path source, Path target, boolean replace) throws Exception {
        if (source == null || target == null) return;
        Path base = source.toAbsolutePath().normalize();
        Path destRoot = target.toAbsolutePath().normalize();
        for (Path p : walk(base)) {
            Path out = destRoot.resolve(base.relativize(p).toString());
            if (isDirectory(p)) {
                createDirectories(out);
            } else {
                if (out.getParent() != null) createDirectories(out.getParent());
                copy(p, out, replace);
            }
        }
    }

    @Override
    public void move(Path source, Path target, boolean replace, boolean atomic) throws Exception {
        if (atomic) {
            List<CopyOption> options = new ArrayList<>();
            if (replace) options.add(StandardCopyOption.REPLACE_EXISTING);
            options.add(StandardCopyOption.ATOMIC_MOVE);
            try {
                Files.move(source, target, options.toArray(CopyOption[]::new));
                return;
            } catch (Exception ignored) {
                // 跨文件系统等不支持原子移动时退回普通 move
            }
        }
        CopyOption[] options = replace
                ? new CopyOption[]{StandardCopyOption.REPLACE_EXISTING}
                : new CopyOption[0];
        Files.move(source, target, options);
    }

    @Override
    public void delete(Path path) throws Exception {
        Files.delete(path);
    }

    @Override
    public void deleteIfExists(Path path) throws Exception {
        Files.deleteIfExists(path);
    }

    @Override
    public void deleteTree(Path path) {
        if (path == null || !Files.exists(path)) return;
        try (Stream<Path> walk = Files.walk(path)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (Exception e) {
                    log.warn("删除文件/目录失败：{}（{}）", p, e.getMessage());
                }
            });
        } catch (Exception e) {
            log.warn("遍历待删除目录失败：{}（{}）", path, e.getMessage());
        }
        if (Files.exists(path)) log.warn("目录删除后仍存在：{}", path);
    }

    @Override
    public void writeStringAtomic(Path target, String content) throws Exception {
        Path parent = target.getParent();
        if (parent != null) Files.createDirectories(parent);
        Path tmp = target.resolveSibling("." + target.getFileName() + "." + UUID.randomUUID().toString().substring(0, 8) + ".tmp");
        Files.writeString(tmp, content, StandardCharsets.UTF_8);
        move(tmp, target, true, true);
    }
}
