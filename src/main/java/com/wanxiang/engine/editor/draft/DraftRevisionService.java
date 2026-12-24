package com.wanxiang.engine.editor.draft;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.service.LocalLogService;
import com.wanxiang.engine.service.store.FileStore;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;
import lombok.extern.slf4j.Slf4j;

/** 草稿修订快照、恢复与差异计算，从 DraftService 抽离。 */
@Slf4j
final class DraftRevisionService {

    private static final int MAX_REVISIONS = 50;

    private final DraftService draftService;
    private final ObjectMapper om;
    private final LocalLogService localLog;
    private final FileStore fileStore;

    DraftRevisionService(DraftService draftService, ObjectMapper om, LocalLogService localLog) {
        this.draftService = draftService;
        this.om = om;
        this.localLog = localLog;
        this.fileStore = draftService.fileStore();
    }

    Map<String, Object> listRevisions(String draftId) {
        synchronized (draftService.lockFor(draftId)) {
            DraftMeta meta = draftService.readMeta(draftId);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("currentRevision", meta.getRevision());
            out.put("revisions", readRevisionIndex(draftId));
            return out;
        }
    }

    Map<String, Object> restoreRevision(String draftId, int revision) throws Exception {
        synchronized (draftService.lockFor(draftId)) {
            DraftMeta meta = draftService.readMeta(draftId);
            Path dir = draftService.draftDir(draftId);
            Path snapDir = dir.resolve(".revisions").resolve(String.valueOf(revision));
            if (!fileStore.isDirectory(snapDir)) throw new IllegalArgumentException("Revision not found: " + revision);
            for (Path p : DraftPathUtils.listVisibleFiles(fileStore, dir)) fileStore.delete(p);
            DraftPathUtils.copyVisibleTree(fileStore, snapDir, dir, false);
            // 快照不包含 .draft.json，元信息以当前为准；恢复本身生成一个新的线性修订
            meta.setRevision(meta.getRevision() + 1);
            meta.setUpdatedAt(Instant.now().toString());
            draftService.syncMetaFromManifest(meta);
            draftService.saveMeta(draftId, meta);
            snapshotDraft(draftId, meta.getRevision(), "restore revision " + revision, "system");
            localLog.activity("editor", "restore_revision", DraftService.ctx("draftId", draftId, "revision", revision, "newRevision", meta.getRevision()));
            return draftService.getDraft(draftId);
        }
    }

    /**
     * 查看某个修订相对上一个修订的文件级差异（新增/删除/修改 + 行级增删），
     * 供编辑器可视化查看手动或 AI 的修改内容。
     */
    Map<String, Object> revisionDiff(String draftId, int revision) {
        synchronized (draftService.lockFor(draftId)) {
            draftService.readMeta(draftId);
            Path dir = draftService.draftDir(draftId);
            Path revisionsDir = dir.resolve(".revisions");
            List<Map<String, Object>> index = readRevisionIndex(draftId);
            Map<String, Object> entry = index.stream()
                    .filter(e -> DraftService.num(e.get("revision"), -1) == revision).findFirst().orElse(null);
            if (entry == null) throw new IllegalArgumentException("Revision not found: " + revision);
            int prev = -1;
            for (Map<String, Object> e : index) {
                int rn = DraftService.num(e.get("revision"), -1);
                if (rn < revision && rn > prev) prev = rn;
            }
            Path toDir = revisionsDir.resolve(String.valueOf(revision));
            if (!fileStore.isDirectory(toDir)) throw new IllegalArgumentException("Revision snapshot is missing: " + revision);
            Path fromDir = prev >= 0 ? revisionsDir.resolve(String.valueOf(prev)) : null;
            return buildRangeDiff(fromDir, toDir, prev < 0 ? null : prev, revision, entry);
        }
    }

    /** 两个指定修订之间的累计差异（用于 AI 一轮对话多次写入后的“本轮改动”汇总） */
    Map<String, Object> revisionRangeDiff(String draftId, int fromRevision, int toRevision) {
        synchronized (draftService.lockFor(draftId)) {
            draftService.readMeta(draftId);
            Path dir = draftService.draftDir(draftId);
            Path revisionsDir = dir.resolve(".revisions");
            List<Map<String, Object>> index = readRevisionIndex(draftId);
            Map<String, Object> entry = index.stream()
                    .filter(e -> DraftService.num(e.get("revision"), -1) == toRevision).findFirst().orElse(null);
            if (entry == null) throw new IllegalArgumentException("Revision not found: " + toRevision);
            if (fromRevision < 0) throw new IllegalArgumentException("from must be >= 0");
            Path toDir = revisionsDir.resolve(String.valueOf(toRevision));
            if (!fileStore.isDirectory(toDir)) throw new IllegalArgumentException("Revision snapshot is missing: " + toRevision);
            Path fromDir = revisionsDir.resolve(String.valueOf(fromRevision));
            if (!fileStore.isDirectory(fromDir)) throw new IllegalArgumentException("Revision snapshot is missing: " + fromRevision);
            return buildRangeDiff(fromDir, toDir, fromRevision, toRevision, entry);
        }
    }

    private Map<String, Object> buildRangeDiff(Path fromDir, Path toDir, Integer fromRevision, int toRevision,
                                               Map<String, Object> entry) {
        Map<String, String> fromFiles = readSnapshotTexts(fromDir);
        Map<String, String> toFiles = readSnapshotTexts(toDir);
        TreeSet<String> paths = new TreeSet<>();
        paths.addAll(fromFiles.keySet());
        paths.addAll(toFiles.keySet());
        List<Map<String, Object>> changes = new ArrayList<>();
        for (String path : paths) {
            String a = fromFiles.get(path);
            String b = toFiles.get(path);
            if (Objects.equals(a, b)) continue;
            String status = a == null ? "added" : (b == null ? "deleted" : "modified");
            List<String> aLines = a == null ? List.of() : DraftDiffUtils.splitLines(a);
            List<String> bLines = b == null ? List.of() : DraftDiffUtils.splitLines(b);
            List<Map<String, Object>> lines = DraftDiffUtils.diffLines(aLines, bLines);
            int additions = 0;
            int deletions = 0;
            for (Map<String, Object> line : lines) {
                if ("add".equals(line.get("type"))) additions++;
                else if ("del".equals(line.get("type"))) deletions++;
            }
            boolean truncated = false;
            if (lines.size() > 1500) {
                lines = new ArrayList<>(lines.subList(0, 1500));
                truncated = true;
            }
            Map<String, Object> ch = new LinkedHashMap<>();
            ch.put("path", path);
            ch.put("status", status);
            ch.put("additions", additions);
            ch.put("deletions", deletions);
            ch.put("truncated", truncated);
            ch.put("lines", lines);
            changes.add(ch);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("revision", toRevision);
        out.put("previousRevision", fromRevision);
        out.put("time", entry.get("time"));
        out.put("summary", entry.get("summary"));
        out.put("author", entry.get("author"));
        out.put("changes", changes);
        return out;
    }

    private Map<String, String> readSnapshotTexts(Path dir) {
        Map<String, String> out = new LinkedHashMap<>();
        if (dir == null || !fileStore.isDirectory(dir)) return out;
        for (Path p : DraftPathUtils.listVisibleFiles(fileStore, dir)) {
            String rel = DraftPathUtils.relative(dir, p);
            try {
                long size = fileStore.size(p);
                if (size > DraftService.MAX_FILE_BYTES) continue;
                out.put(rel, fileStore.readString(p));
            } catch (Exception ignored) {
                log.debug("读取修订快照文件失败：{}（{}）", p, ignored.getMessage());
            }
        }
        return out;
    }

    private List<Map<String, Object>> readRevisionIndex(String draftId) {
        Path index = draftService.draftDir(draftId).resolve(".revisions").resolve("index.json");
        if (!fileStore.isRegularFile(index)) return List.of();
        try {
            List<Map<String, Object>> list = om.readValue(fileStore.readString(index), new TypeReference<List<Map<String, Object>>>() {});
            return list == null ? List.of() : list;
        } catch (Exception e) {
            return List.of();
        }
    }

    void snapshotDraft(String draftId, int revision, String summary, String author) throws Exception {
        Path dir = draftService.draftDir(draftId);
        Path revisionsDir = dir.resolve(".revisions");
        Path snapDir = revisionsDir.resolve(String.valueOf(revision));
        DraftPathUtils.deleteTree(fileStore, snapDir);
        fileStore.createDirectories(snapDir);
        DraftPathUtils.copyVisibleTree(fileStore, dir, snapDir, false);
        List<Map<String, Object>> index = new ArrayList<>(readRevisionIndex(draftId));
        index.removeIf(e -> DraftService.num(e.get("revision"), -1) == revision);
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("revision", revision);
        entry.put("time", Instant.now().toString());
        entry.put("summary", summary == null ? "" : summary);
        entry.put("author", author == null ? "" : author);
        entry.put("files", DraftPathUtils.listVisibleFiles(fileStore, snapDir).size());
        index.add(entry);
        index.sort(Comparator.comparingInt(e -> DraftService.num(e.get("revision"), 0)));
        while (index.size() > MAX_REVISIONS) {
            Map<String, Object> old = index.remove(0);
            DraftPathUtils.deleteTree(fileStore, revisionsDir.resolve(String.valueOf(DraftService.num(old.get("revision"), 0))));
        }
        fileStore.createDirectories(revisionsDir);
        DraftPathUtils.atomicWrite(fileStore, revisionsDir.resolve("index.json"), om.writerWithDefaultPrettyPrinter().writeValueAsString(index) + "\n");
    }
}
