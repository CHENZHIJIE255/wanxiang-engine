package com.wanxiang.engine.editor.agent;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.i18n.ResourceMessages;
import com.wanxiang.engine.editor.draft.DraftService;
import com.wanxiang.engine.editor.prompt.EditorMessageFactory;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import com.wanxiang.engine.service.store.FileStore;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 编辑器 Agent 会话文件读写与路径校验，从 AgentService 抽离。 */
@lombok.extern.slf4j.Slf4j
public final class EditorSessionStore {

    private EditorSessionStore() {}

    public static Path sessionFile(DraftService draftService, ScenarioRuntimePaths runtimePaths, String draftId, String sessionId) {
        if (sessionId == null || !runtimePaths.isValidId(sessionId) || sessionId.contains("..")) {
            throw new IllegalArgumentException("Invalid session ID: " + sessionId);
        }
        Path sessionsDir = draftService.draftDirPath(draftId).resolve(".agent").resolve("sessions");
        Path file = sessionsDir.resolve(sessionId + ".json").normalize();
        if (!file.startsWith(sessionsDir.normalize())) throw new IllegalArgumentException("Invalid session ID: " + sessionId);
        return file;
    }

    public static AgentSession load(DraftService draftService, ScenarioRuntimePaths runtimePaths, ObjectMapper om,
                             String draftId, String sessionId) {
        Path f = sessionFile(draftService, runtimePaths, draftId, sessionId);
        FileStore store = draftService.fileStore();
        if (!store.isRegularFile(f)) throw new IllegalArgumentException("Session not found: " + sessionId);
        try {
            AgentSession s = read(store, f, om);
            if (s.getDraftId() == null) s.setDraftId(draftId);
            if (s.getId() == null) s.setId(sessionId);
            if (s.getUsage() == null) s.setUsage(EditorUsage.defaultUsage());
            return s;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to read session: " + e.getMessage(), e);
        }
    }

    public static AgentSession read(FileStore store, Path f, ObjectMapper om) throws Exception {
        return om.readValue(store.readString(f), AgentSession.class);
    }

    public static void save(DraftService draftService, ScenarioRuntimePaths runtimePaths, ObjectMapper om, AgentSession s) {
        try {
            Path f = sessionFile(draftService, runtimePaths, s.getDraftId(), s.getId());
            FileStore store = draftService.fileStore();
            store.createDirectories(f.getParent());
            s.setUpdatedAt(Instant.now().toString());
            if (s.getUsage() == null) s.setUsage(EditorUsage.defaultUsage());
            store.writeStringAtomic(f, om.writerWithDefaultPrettyPrinter().writeValueAsString(s) + "\n");
        } catch (Exception e) {
            throw new IllegalStateException("Failed to save session: " + e.getMessage(), e);
        }
    }

    public static String newSessionId() {
        return "s_" + Long.toString(System.currentTimeMillis(), 36) + "_"
                + UUID.randomUUID().toString().replace("-", "").substring(0, 4);
    }

    public static List<Map<String, Object>> listSessions(DraftService draftService, ObjectMapper om, String draftId) {
        draftService.readMeta(draftId);
        Path dir = draftService.draftDirPath(draftId).resolve(".agent").resolve("sessions");
        List<Map<String, Object>> out = new ArrayList<>();
        FileStore store = draftService.fileStore();
        if (!store.isDirectory(dir)) return out;
        try {
            for (Path f : store.list(dir)) {
                if (!store.isRegularFile(f) || !f.getFileName().toString().endsWith(".json")) continue;
                try {
                    AgentSession s = read(store, f, om);
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("id", s.getId());
                    item.put("draftId", s.getDraftId());
                    item.put("title", s.getTitle());
                    item.put("status", s.getStatus());
                    item.put("createdAt", s.getCreatedAt());
                    item.put("updatedAt", s.getUpdatedAt());
                    item.put("messageCount", s.getMessages() == null ? 0 : s.getMessages().size());
                    item.put("plan", s.getPlan() == null ? List.of() : s.getPlan());
                    item.put("usage", s.getUsage() == null ? Map.of() : s.getUsage());
                    out.add(item);
                } catch (Exception e) {
                    log.warn("读取 Agent 会话失败（{}）：{}", f.getFileName(), e.getMessage());
                }
            }
        } catch (Exception e) {
            log.warn("扫描 Agent 会话目录失败：{}", e.getMessage());
        }
        out.sort(Comparator.comparing((Map<String, Object> m) -> String.valueOf(m.getOrDefault("updatedAt", ""))).reversed());
        return out;
    }

    public static void recoverInterrupted(DraftService draftService, ScenarioRuntimePaths runtimePaths, ObjectMapper om) {
        Path draftsRoot = runtimePaths.draftsRoot();
        FileStore store = draftService.fileStore();
        if (!store.isDirectory(draftsRoot)) return;
        try {
            for (Path draftDir : store.list(draftsRoot)) {
                if (!store.isDirectory(draftDir)) continue;
                String draftId = draftDir.getFileName().toString();
                if (!runtimePaths.isValidId(draftId)) continue;
                Path sessionsDir = draftDir.resolve(".agent").resolve("sessions");
                if (!store.isDirectory(sessionsDir)) continue;
                try {
                    for (Path f : store.list(sessionsDir)) {
                        if (!store.isRegularFile(f) || !f.getFileName().toString().endsWith(".json")) continue;
                        try {
                            AgentSession s = read(store, f, om);
                            if (!"running".equals(s.getStatus())) continue;
                            s.setStatus("error");
                            s.setLastError("Server restarted while the task was running; click Retry to continue");
                            EditorMessageFactory.ensureMessages(s).add(EditorMessageFactory.message(
                                    "assistant", "status", "The server restarted while this task was running. You can retry it.", null, null, null));
                            save(draftService, runtimePaths, om, s);
                            log.warn("已恢复中断的编辑器 Agent 会话：{}/{}", draftId, s.getId());
                        } catch (Exception e) {
                            log.warn("恢复 Agent 会话失败（{}）：{}", f.getFileName(), e.getMessage());
                        }
                    }
                } catch (Exception ignored) {
                    // 单个草稿目录扫描失败不影响其他草稿的恢复
                }
            }
        } catch (Exception e) {
            log.warn("扫描 Agent 会话恢复失败：{}", e.getMessage());
        }
    }

    public static boolean isDefaultTitle(String title) {
        return ResourceMessages.get("editor", "zh-CN", "session.default_title").equals(title)
                || ResourceMessages.get("editor", "en", "session.default_title").equals(title);
    }

    public static Map<String, Object> snapshot(ObjectMapper om, AgentSession s) {
        Map<String, Object> out = om.convertValue(s, new TypeReference<LinkedHashMap<String, Object>>() {});
        if (out.get("plan") == null) out.put("plan", new ArrayList<>());
        if (out.get("messages") == null) out.put("messages", new ArrayList<>());
        if (out.get("usage") == null) out.put("usage", EditorUsage.defaultUsage());
        return out;
    }
}
