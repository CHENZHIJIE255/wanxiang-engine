package com.wanxiang.engine.editor.draft;

import com.wanxiang.engine.service.LocalLogService;
import com.wanxiang.engine.service.store.FileStore;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;

/** 草稿文件级操作：列出/读取/批量写入/patch/删除/重命名/回滚文件。 */
@Slf4j
final class DraftFileService {

    private final DraftService draftService;
    private final LocalLogService localLog;
    private final FileStore fileStore;

    DraftFileService(DraftService draftService, LocalLogService localLog) {
        this.draftService = draftService;
        this.localLog = localLog;
        this.fileStore = draftService.fileStore();
    }

    public List<Map<String, Object>> listFiles(String draftId) {
        Path dir = draftService.requireDraftDir(draftId);
        List<Map<String, Object>> files = new ArrayList<>();
        try {
            for (Path p : fileStore.walk(dir)) {
                if (!fileStore.isRegularFile(p)) continue;
                String rel = DraftPathUtils.relative(dir, p);
                if (DraftPathUtils.isHiddenRelative(rel)) continue;
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("path", rel);
                try {
                    item.put("size", fileStore.size(p));
                    item.put("modified", fileStore.lastModified(p).toString());
                } catch (Exception ignored) {
                    log.debug("读取草稿文件元信息失败：{}（{}）", p, ignored.getMessage());
                    item.put("size", 0);
                }
                files.add(item);
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to list draft files: " + e.getMessage(), e);
        }
        files.sort(Comparator.comparing(m -> String.valueOf(m.get("path"))));
        return files;
    }


    public Map<String, Object> readFile(String draftId, String relativePath) {
        Path dir = draftService.requireDraftDir(draftId);
        Path file = DraftPathUtils.resolveDraftFile(dir, relativePath);
        Map<String, Object> out = new LinkedHashMap<>();
        String rel = DraftPathUtils.relative(dir, file);
        out.put("path", rel);
        if (!fileStore.isRegularFile(file)) {
            out.put("exists", false);
            out.put("content", "");
            out.put("size", 0);
            return out;
        }
        try {
            long size = fileStore.size(file);
            if (size > DraftService.MAX_FILE_BYTES) throw new IllegalArgumentException("File is too large to edit: " + rel);
            String content = fileStore.readString(file);
            out.put("exists", true);
            out.put("content", content);
            out.put("size", size);
            out.put("modified", fileStore.lastModified(file).toString());
            return out;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to read draft file: " + e.getMessage(), e);
        }
    }


    public Map<String, Object> writeFile(String draftId, String relativePath, String content, String summary, String author) throws Exception {
        Map<String, String> files = new LinkedHashMap<>();
        files.put(relativePath, content == null ? "" : content);
        Map<String, Object> batch = writeFiles(draftId, files, summary, author);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> written = (List<Map<String, Object>>) batch.get("files");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("path", written.get(0).get("path"));
        out.put("size", written.get(0).get("size"));
        out.put("revision", batch.get("revision"));
        out.put("updatedAt", batch.get("updatedAt"));
        return out;
    }

    /** 批量写入多个草稿文件：先整体校验路径/大小，再原子写每个文件，最终只生成一个 revision 快照 */
    public Map<String, Object> writeFiles(String draftId, Map<String, String> fileContents, String summary, String author) throws Exception {
        if (fileContents == null || fileContents.isEmpty()) throw new IllegalArgumentException("No files to write");
        synchronized (draftService.lockFor(draftId)) {
            DraftMeta meta = draftService.readMeta(draftId);
            Path dir = draftService.draftDir(draftId);
            Map<String, String> normalized = new LinkedHashMap<>();
            Map<Path, String> targets = new LinkedHashMap<>();
            for (Map.Entry<String, String> e : fileContents.entrySet()) {
                Path file = DraftPathUtils.resolveDraftFile(dir, e.getKey());
                String rel = DraftPathUtils.relative(dir, file);
                String text = e.getValue() == null ? "" : e.getValue();
                if (text.getBytes(StandardCharsets.UTF_8).length > DraftService.MAX_FILE_BYTES) {
                    throw new IllegalArgumentException("File content exceeds the 2MB limit: " + rel);
                }
                normalized.put(rel, text);
                targets.put(file, text);
            }
            for (Map.Entry<Path, String> e : targets.entrySet()) {
                fileStore.createDirectories(e.getKey().getParent());
                DraftPathUtils.atomicWrite(fileStore, e.getKey(), e.getValue());
            }
            meta.setRevision(meta.getRevision() + 1);
            String now = Instant.now().toString();
            meta.setUpdatedAt(now);
            if (normalized.containsKey("scenario.json")) draftService.syncMetaFromManifest(meta);
            draftService.saveMeta(draftId, meta);
            String note;
            if (summary == null || summary.isBlank()) {
                note = normalized.size() == 1 ? "write " + normalized.keySet().iterator().next() : "write " + normalized.size() + " files";
            } else if (normalized.size() == 1) {
                note = summary + ": " + normalized.keySet().iterator().next();
            } else {
                note = summary + " (" + normalized.size() + " files)";
            }
            draftService.snapshotDraft(draftId, meta.getRevision(), note, author);
            String singlePath = normalized.size() == 1 ? normalized.keySet().iterator().next() : "";
            if (normalized.size() == 1) {
                localLog.activity("editor", "write_file", DraftService.ctx("draftId", draftId, "path", singlePath,
                        "revision", meta.getRevision(), "author", author));
            } else {
                localLog.activity("editor", "write_files", DraftService.ctx("draftId", draftId, "count", normalized.size(),
                        "paths", String.join(",", normalized.keySet()), "revision", meta.getRevision(), "author", author));
            }
            List<Map<String, Object>> written = new ArrayList<>();
            for (Map.Entry<String, String> e : normalized.entrySet()) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("path", e.getKey());
                item.put("size", e.getValue().getBytes(StandardCharsets.UTF_8).length);
                written.add(item);
            }
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("files", written);
            out.put("revision", meta.getRevision());
            out.put("updatedAt", meta.getUpdatedAt());
            return out;
        }
    }


    public Map<String, Object> patchFile(String draftId, String relativePath, String oldText, String newText,
                                         boolean replaceAll, String author) throws Exception {
        if (oldText == null || oldText.isEmpty()) throw new IllegalArgumentException("oldText is required for patch_file");
        synchronized (draftService.lockFor(draftId)) {
            Map<String, Object> current = readFile(draftId, relativePath);
            if (!Boolean.TRUE.equals(current.get("exists"))) {
                throw new IllegalArgumentException("File does not exist: " + relativePath);
            }
            String content = String.valueOf(current.get("content"));
            int count = DraftService.countOccurrences(content, oldText);
            if (count == 0) throw new IllegalArgumentException("oldText was not found in " + relativePath);
            if (!replaceAll && count > 1) {
                throw new IllegalArgumentException("oldText occurs " + count + " times in " + relativePath + "; provide more context or set replaceAll=true");
            }
            String updated = replaceAll ? content.replace(oldText, newText == null ? "" : newText)
                    : content.replaceFirst(java.util.regex.Pattern.quote(oldText), java.util.regex.Matcher.quoteReplacement(newText == null ? "" : newText));
            return writeFile(draftId, relativePath, updated, "patch", author);
        }
    }


    public Map<String, Object> deleteFile(String draftId, String relativePath, String author) throws Exception {
        synchronized (draftService.lockFor(draftId)) {
            DraftMeta meta = draftService.readMeta(draftId);
            Path dir = draftService.draftDir(draftId);
            Path file = DraftPathUtils.resolveDraftFile(dir, relativePath);
            String rel = DraftPathUtils.relative(dir, file);
            if ("scenario.json".equals(rel)) throw new IllegalArgumentException("scenario.json cannot be deleted");
            if (!fileStore.isRegularFile(file)) throw new IllegalArgumentException("File does not exist: " + rel);
            fileStore.delete(file);
            DraftPathUtils.pruneEmptyParents(fileStore, file.getParent(), dir);
            meta.setRevision(meta.getRevision() + 1);
            meta.setUpdatedAt(Instant.now().toString());
            draftService.saveMeta(draftId, meta);
            draftService.snapshotDraft(draftId, meta.getRevision(), "delete " + rel, author);
            localLog.activity("editor", "delete_file", DraftService.ctx("draftId", draftId, "path", rel, "revision", meta.getRevision()));
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("deleted", true);
            out.put("path", rel);
            out.put("revision", meta.getRevision());
            return out;
        }
    }


    public Map<String, Object> renameFile(String draftId, String fromPath, String toPath, String author) throws Exception {
        synchronized (draftService.lockFor(draftId)) {
            DraftMeta meta = draftService.readMeta(draftId);
            Path dir = draftService.draftDir(draftId);
            Path from = DraftPathUtils.resolveDraftFile(dir, fromPath);
            Path to = DraftPathUtils.resolveDraftFile(dir, toPath);
            String fromRel = DraftPathUtils.relative(dir, from);
            String toRel = DraftPathUtils.relative(dir, to);
            if (fromRel.equals(toRel)) throw new IllegalArgumentException("Source and destination are the same: " + fromRel);
            if ("scenario.json".equals(fromRel)) throw new IllegalArgumentException("scenario.json cannot be renamed or moved");
            if (!fileStore.isRegularFile(from)) throw new IllegalArgumentException("File does not exist: " + fromRel);
            if (fileStore.exists(to)) throw new IllegalArgumentException("Destination already exists: " + toRel);
            fileStore.createDirectories(to.getParent());
            fileStore.move(from, to, false, false);
            DraftPathUtils.pruneEmptyParents(fileStore, from.getParent(), dir);
            meta.setRevision(meta.getRevision() + 1);
            meta.setUpdatedAt(Instant.now().toString());
            draftService.saveMeta(draftId, meta);
            draftService.snapshotDraft(draftId, meta.getRevision(), "rename " + fromRel + " -> " + toRel, author);
            localLog.activity("editor", "rename_file", DraftService.ctx("draftId", draftId, "from", fromRel, "to", toRel, "revision", meta.getRevision()));
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("renamed", true);
            out.put("from", fromRel);
            out.put("to", toRel);
            out.put("revision", meta.getRevision());
            return out;
        }
    }


    public Map<String, Object> deleteFiles(String draftId, List<String> paths, String author) throws Exception {
        synchronized (draftService.lockFor(draftId)) {
            if (paths == null || paths.isEmpty()) throw new IllegalArgumentException("files is required and must not be empty");
            DraftMeta meta = draftService.readMeta(draftId);
            Path dir = draftService.draftDir(draftId);
            Map<String, Path> targets = new LinkedHashMap<>();
            for (String raw : paths) {
                Path file = DraftPathUtils.resolveDraftFile(dir, raw);
                String rel = DraftPathUtils.relative(dir, file);
                if ("scenario.json".equals(rel)) throw new IllegalArgumentException("scenario.json cannot be deleted");
                if (!fileStore.isRegularFile(file)) throw new IllegalArgumentException("File does not exist: " + rel);
                targets.put(rel, file);
            }
            for (Map.Entry<String, Path> e : targets.entrySet()) {
                fileStore.delete(e.getValue());
                DraftPathUtils.pruneEmptyParents(fileStore, e.getValue().getParent(), dir);
            }
            meta.setRevision(meta.getRevision() + 1);
            meta.setUpdatedAt(Instant.now().toString());
            draftService.saveMeta(draftId, meta);
            draftService.snapshotDraft(draftId, meta.getRevision(), "delete " + targets.size() + " files", author);
            localLog.activity("editor", "delete_files", DraftService.ctx("draftId", draftId, "count", targets.size(), "revision", meta.getRevision()));
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("deleted", true);
            out.put("paths", new ArrayList<>(targets.keySet()));
            out.put("revision", meta.getRevision());
            return out;
        }
    }


    public Map<String, Object> revertFile(String draftId, String relativePath, int revision, String author) throws Exception {
        synchronized (draftService.lockFor(draftId)) {
            if (revision < 0) throw new IllegalArgumentException("revision must be >= 0");
            draftService.readMeta(draftId);
            Path dir = draftService.draftDir(draftId);
            Path target = DraftPathUtils.resolveDraftFile(dir, relativePath);
            String rel = DraftPathUtils.relative(dir, target);
            Path revisionsDir = dir.resolve(".revisions").toAbsolutePath().normalize();
            Path snap = revisionsDir.resolve(String.valueOf(revision)).resolve(rel).normalize();
            if (!snap.startsWith(revisionsDir)) throw new IllegalArgumentException("Invalid revision file path");
            if (!fileStore.isRegularFile(snap)) throw new IllegalArgumentException("File not found in revision " + revision + ": " + rel);
            String content = fileStore.readString(snap);
            Map<String, Object> written = writeFile(draftId, rel, content, "revert " + rel + " to revision " + revision, author);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("reverted", true);
            out.put("path", written.get("path"));
            out.put("fromRevision", revision);
            out.put("revision", written.get("revision"));
            out.put("size", written.get("size"));
            return out;
        }
    }

}
