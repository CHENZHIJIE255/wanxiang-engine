package com.wanxiang.engine.editor.draft;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/** 草稿路径沙箱/相对路径工具，从 DraftService 抽离的静态路径逻辑。 */
final class DraftPathUtils {

    private static final Set<String> TEXT_EXTS = Set.of(".json", ".jsonl", ".md", ".txt");

    private DraftPathUtils() {}

    static Path resolveDraftFile(Path dir, String relativePath) {
        String rel = normalizeRelativePath(relativePath);
        String lower = rel.toLowerCase(Locale.ROOT);
        if (TEXT_EXTS.stream().noneMatch(lower::endsWith)) {
            throw new IllegalArgumentException("Unsupported draft file type (allowed: .json, .jsonl, .md, .txt): " + relativePath);
        }
        Path base = dir.toAbsolutePath().normalize();
        Path p = base.resolve(rel).normalize();
        if (!p.startsWith(base) || p.equals(base)) {
            throw new IllegalArgumentException("Invalid draft file path: " + relativePath);
        }
        return p;
    }

    static String normalizeRelativePath(String raw) {
        if (raw == null || raw.isBlank()) throw new IllegalArgumentException("File path is required");
        String s = raw.trim().replace('\\', '/');
        if (s.startsWith("/") || s.matches("^[A-Za-z]:.*") || s.contains("\0")) {
            throw new IllegalArgumentException("Invalid draft file path: " + raw);
        }
        if (s.endsWith("/")) throw new IllegalArgumentException("Invalid draft file path: " + raw);
        String[] parts = s.split("/", -1);
        for (String part : parts) {
            if (part.isEmpty() || ".".equals(part) || "..".equals(part) || part.startsWith(".")) {
                throw new IllegalArgumentException("Invalid draft file path (hidden or traversal segments are not allowed): " + raw);
            }
        }
        return String.join("/", parts);
    }

    static String sanitizeReferenceName(String raw) {
        String name = raw == null ? "" : raw.trim().replace('\\', '/');
        int idx = name.lastIndexOf('/');
        if (idx >= 0) name = name.substring(idx + 1);
        name = name.replaceAll("[\\r\\n\\t\\x00]", "_").replaceAll("^[.]+", "");
        if (name.isBlank()) throw new IllegalArgumentException("Reference file name is required");
        if (name.length() > 120) {
            int dot = name.lastIndexOf('.');
            String ext = dot > 0 ? name.substring(dot) : "";
            name = name.substring(0, Math.min(100, 120 - ext.length())) + ext;
        }
        return name;
    }

    static boolean isHiddenRelative(String rel) {
        if (rel == null || rel.isEmpty()) return false;
        for (String part : rel.replace('\\', '/').split("/")) {
            if (part.startsWith(".")) return true;
        }
        return false;
    }

    static String relative(Path base, Path p) {
        return base.toAbsolutePath().normalize().relativize(p.toAbsolutePath().normalize()).toString().replace('\\', '/');
    }



    static List<Path> listVisibleFiles(Path root) {
        List<Path> out = new ArrayList<>();
        if (!Files.isDirectory(root)) return out;
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path p : walk.filter(Files::isRegularFile).toList()) {
                String rel = DraftPathUtils.relative(root, p);
                if (!DraftPathUtils.isHiddenRelative(rel)) out.add(p);
            }
        } catch (Exception ignored) { }
        return out;
    }

    static void copyVisibleTree(Path source, Path target, boolean deleteExisting) throws Exception {
        Path srcBase = source.toAbsolutePath().normalize();
        Path dstBase = target.toAbsolutePath().normalize();
        if (deleteExisting && Files.isDirectory(dstBase)) {
            for (Path p : listVisibleFiles(dstBase)) Files.delete(p);
        }
        if (!Files.isDirectory(srcBase)) return;
        try (Stream<Path> walk = Files.walk(srcBase)) {
            for (Path p : walk.sorted().toList()) {
                String rel = DraftPathUtils.relative(srcBase, p);
                if (rel.isEmpty()) continue;
                if (DraftPathUtils.isHiddenRelative(rel)) continue;
                Path out = dstBase.resolve(rel);
                if (Files.isDirectory(p)) {
                    Files.createDirectories(out);
                } else if (Files.isRegularFile(p)) {
                    Files.createDirectories(out.getParent());
                    Files.copy(p, out, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    static void pruneEmptyParents(Path dir, Path root) {
        Path cur = dir;
        Path stop = root.toAbsolutePath().normalize();
        while (cur != null && !cur.equals(stop) && cur.startsWith(stop)) {
            try {
                try (Stream<Path> list = Files.list(cur)) {
                    if (list.findAny().isPresent()) break;
                }
                Files.deleteIfExists(cur);
            } catch (Exception e) {
                break;
            }
            cur = cur.getParent();
        }
    }

    static void atomicWrite(Path target, String content) throws Exception {
        Files.createDirectories(target.getParent());
        Path tmp = target.resolveSibling("." + target.getFileName() + "." + UUID.randomUUID().toString().substring(0, 8) + ".tmp");
        Files.writeString(tmp, content, StandardCharsets.UTF_8);
        try {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception e) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    static JsonNode readOrEmptyObject(ObjectMapper om, Path file) {
        try {
            if (!Files.isRegularFile(file)) return om.createObjectNode();
            JsonNode n = om.readTree(file.toFile());
            return n instanceof ObjectNode ? n : om.createObjectNode();
        } catch (Exception e) {
            return om.createObjectNode();
        }
    }

    static void deleteTree(Path path) {
        if (path == null || !Files.exists(path)) return;
        try (Stream<Path> walk = Files.walk(path)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try { Files.deleteIfExists(p); } catch (Exception ignored) { }
            });
        } catch (Exception ignored) { }
    }
}
