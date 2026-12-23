package com.wanxiang.engine.editor.draft;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.service.LocalLogService;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** 草稿参考资料（.refs）管理，从 DraftService 抽离。 */
@Slf4j
@Service
public class DraftReferenceService {

    private static final Set<String> REF_EXTS = Set.of(".txt", ".md", ".markdown", ".json", ".jsonl", ".csv", ".yaml", ".yml", ".html", ".htm");
    private static final long MAX_REF_BYTES = 1024L * 1024;
    private static final long MAX_REF_TOTAL_BYTES = 16L * 1024 * 1024;
    private static final int MAX_REF_FILES = 100;
    private final ScenarioRuntimePaths runtimePaths;
    private final ObjectMapper om;
    private final LocalLogService localLog;
    private final Map<String, Object> locks = new ConcurrentHashMap<>();

    public DraftReferenceService(ScenarioRuntimePaths runtimePaths, ObjectMapper om, LocalLogService localLog) {
        this.runtimePaths = runtimePaths;
        this.om = om;
        this.localLog = localLog;
    }

    public List<Map<String, Object>> listReferences(String draftId) {
        Path dir = requireDraftDir(draftId);
        return readRefIndex(dir);
    }

    public Map<String, Object> addReference(String draftId, String originalName, byte[] bytes) throws Exception {
        synchronized (lockFor(draftId)) {
            requireDraftDir(draftId);
            String name = DraftPathUtils.sanitizeReferenceName(originalName);
            String lower = name.toLowerCase(Locale.ROOT);
            if (REF_EXTS.stream().noneMatch(lower::endsWith)) {
                throw new IllegalArgumentException("Unsupported reference file type (text formats only): " + name);
            }
            if (bytes == null || bytes.length == 0) throw new IllegalArgumentException("Reference file is empty: " + name);
            if (bytes.length > MAX_REF_BYTES) throw new IllegalArgumentException("Reference file exceeds the 1MB limit: " + name);
            Path refsDir = runtimePaths.draftReferencesDir(draftId);
            Path filesDir = refsDir.resolve("files");
            Files.createDirectories(filesDir);
            List<Map<String, Object>> index = readRefIndex(runtimePaths.draftDir(draftId));
            long total = 0;
            for (Map<String, Object> entry : index) {
                String entryName = String.valueOf(entry.get("name"));
                if (entryName.equals(name)) continue;
                total += num(entry.get("size"), 0);
            }
            if (index.size() >= MAX_REF_FILES && index.stream().noneMatch(e -> name.equals(e.get("name")))) {
                throw new IllegalArgumentException("Too many reference files (limit " + MAX_REF_FILES + ")");
            }
            if (total + bytes.length > MAX_REF_TOTAL_BYTES) {
                throw new IllegalArgumentException("Total reference size exceeds the 16MB limit");
            }
            Map<String, Object> existing = index.stream().filter(e -> name.equals(e.get("name"))).findFirst().orElse(null);
            String id = existing != null ? String.valueOf(existing.get("id")) : "ref_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
            Files.write(filesDir.resolve(id), bytes);
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("id", id);
            entry.put("name", name);
            entry.put("size", bytes.length);
            entry.put("addedAt", Instant.now().toString());
            index.removeIf(e -> name.equals(e.get("name")));
            index.add(entry);
            index.sort(Comparator.comparing(e -> String.valueOf(e.get("name"))));
            writeRefIndex(draftId, index);
            localLog.activity("editor", "add_reference", ctx("draftId", draftId, "name", name, "size", bytes.length));
            return entry;
        }
    }

    public Map<String, Object> readReference(String draftId, String nameOrId) {
        Path dir = requireDraftDir(draftId);
        List<Map<String, Object>> index = readRefIndex(dir);
        Map<String, Object> entry = index.stream()
                .filter(e -> nameOrId.equals(e.get("name")) || nameOrId.equals(e.get("id")))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("Reference not found: " + nameOrId));
        Path file = runtimePaths.draftReferencesDir(draftId).resolve("files").resolve(String.valueOf(entry.get("id")));
        if (!Files.isRegularFile(file)) throw new IllegalArgumentException("Reference file is missing: " + nameOrId);
        try {
            byte[] bytes = Files.readAllBytes(file);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("id", entry.get("id"));
            out.put("name", entry.get("name"));
            out.put("size", bytes.length);
            out.put("content", new String(bytes, StandardCharsets.UTF_8));
            return out;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to read reference: " + e.getMessage(), e);
        }
    }

    public boolean deleteReference(String draftId, String nameOrId) throws Exception {
        synchronized (lockFor(draftId)) {
            Path dir = requireDraftDir(draftId);
            List<Map<String, Object>> index = readRefIndex(dir);
            Map<String, Object> entry = index.stream()
                    .filter(e -> nameOrId.equals(e.get("name")) || nameOrId.equals(e.get("id")))
                    .findFirst().orElse(null);
            if (entry == null) return false;
            index.remove(entry);
            Path file = runtimePaths.draftReferencesDir(draftId).resolve("files").resolve(String.valueOf(entry.get("id")));
            try { Files.deleteIfExists(file); } catch (Exception ignored) { }
            writeRefIndex(draftId, index);
            return true;
        }
    }

    public String searchReferences(String draftId, String query) {
        List<Map<String, Object>> index = listReferences(draftId);
        if (index.isEmpty()) return "(No reference files)";
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder();
        for (Map<String, Object> entry : index) {
            String name = String.valueOf(entry.get("name"));
            String content;
            try {
                content = String.valueOf(readReference(draftId, name).get("content"));
            } catch (Exception e) {
                continue;
            }
            String[] lines = content.split("\\r?\\n");
            if (q.isEmpty()) {
                sb.append("--- ").append(name).append(" ---\n");
                sb.append(content, 0, Math.min(content.length(), 1500)).append("\n\n");
            } else {
                int hits = 0;
                for (int i = 0; i < lines.length && hits < 20; i++) {
                    if (lines[i].toLowerCase(Locale.ROOT).contains(q)) {
                        if (hits == 0) sb.append("--- ").append(name).append(" ---\n");
                        sb.append("L").append(i + 1).append(": ").append(lines[i]).append("\n");
                        hits++;
                    }
                }
                if (hits > 0) sb.append("\n");
            }
            if (sb.length() > 12000) {
                sb.append("… (truncated)\n");
                break;
            }
        }
        return sb.length() == 0 ? "(No matches)" : sb.toString();
    }


    private Path requireDraftDir(String draftId) {
        Path dir = runtimePaths.draftDir(draftId);
        if (!Files.isDirectory(dir)) throw new IllegalArgumentException("Draft not found: " + draftId);
        return dir;
    }

    private Object lockFor(String draftId) {
        return locks.computeIfAbsent(draftId, k -> new Object());
    }

    private List<Map<String, Object>> readRefIndex(Path draftDir) {
        Path index = draftDir.resolve(".refs").resolve("index.json");
        if (!Files.isRegularFile(index)) return new ArrayList<>();
        try {
            List<Map<String, Object>> list = om.readValue(index.toFile(), new TypeReference<List<Map<String, Object>>>() {});
            return list == null ? new ArrayList<>() : new ArrayList<>(list);
        } catch (Exception e) {
            log.warn("读取参考资料索引失败：{}", e.getMessage());
            return new ArrayList<>();
        }
    }

    private void writeRefIndex(String draftId, List<Map<String, Object>> index) throws Exception {
        Path refsDir = runtimePaths.draftReferencesDir(draftId);
        Files.createDirectories(refsDir);
        Path target = refsDir.resolve("index.json");
        Path tmp = target.resolveSibling("." + target.getFileName() + "." + UUID.randomUUID().toString().substring(0, 8) + ".tmp");
        Files.writeString(tmp, om.writerWithDefaultPrettyPrinter().writeValueAsString(index) + "\n", StandardCharsets.UTF_8);
        try { Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
        catch (Exception e) { Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING); }
    }

    private static int num(Object v, int def) {
        if (v instanceof Number n) return n.intValue();
        if (v != null) try { return Integer.parseInt(String.valueOf(v).trim()); } catch (Exception ignored) { }
        return def;
    }

    private static Map<String, Object> ctx(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) if (kv[i] != null && kv[i + 1] != null) m.put(String.valueOf(kv[i]), kv[i + 1]);
        return m;
    }
}
