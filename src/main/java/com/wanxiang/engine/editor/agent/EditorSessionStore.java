package com.wanxiang.engine.editor.agent;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.editor.draft.DraftService;
import com.wanxiang.engine.editor.prompt.EditorMessageFactory;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;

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
import java.util.stream.Stream;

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
        if (!Files.isRegularFile(f)) throw new IllegalArgumentException("Session not found: " + sessionId);
        try {
            AgentSession s = read(f, om);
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

    public static AgentSession read(Path f, ObjectMapper om) throws Exception {
        return om.readValue(f.toFile(), AgentSession.class);
    }

    public static void save(DraftService draftService, ScenarioRuntimePaths runtimePaths, ObjectMapper om, AgentSession s) {
        try {
            Path f = sessionFile(draftService, runtimePaths, s.getDraftId(), s.getId());
            Files.createDirectories(f.getParent());
            s.setUpdatedAt(Instant.now().toString());
            if (s.getUsage() == null) s.setUsage(EditorUsage.defaultUsage());
            Path tmp = f.resolveSibling("." + f.getFileName() + "." + UUID.randomUUID().toString().substring(0, 8) + ".tmp");
            Files.writeString(tmp, om.writerWithDefaultPrettyPrinter().writeValueAsString(s) + "\n", StandardCharsets.UTF_8);
            try {
                Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (Exception e) {
                Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
            }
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
        if (!Files.isDirectory(dir)) return out;
        try (Stream<Path> files = Files.list(dir)) {
            for (Path f : files.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".json")).toList()) {
                try {
                    AgentSession s = read(f, om);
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
        if (!Files.isDirectory(draftsRoot)) return;
        try (Stream<Path> dirs = Files.list(draftsRoot)) {
            for (Path draftDir : dirs.filter(Files::isDirectory).toList()) {
                String draftId = draftDir.getFileName().toString();
                if (!runtimePaths.isValidId(draftId)) continue;
                Path sessionsDir = draftDir.resolve(".agent").resolve("sessions");
                if (!Files.isDirectory(sessionsDir)) continue;
                try (Stream<Path> files = Files.list(sessionsDir)) {
                    for (Path f : files.filter(Files::isRegularFile)
                            .filter(p -> p.getFileName().toString().endsWith(".json")).toList()) {
                        try {
                            AgentSession s = read(f, om);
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
                } catch (Exception ignored) { }
            }
        } catch (Exception e) {
            log.warn("扫描 Agent 会话恢复失败：{}", e.getMessage());
        }
    }

    public static boolean isDefaultTitle(String title) {
        return "新对话".equals(title) || "New chat".equals(title);
    }

    public static Map<String, Object> snapshot(ObjectMapper om, AgentSession s) {
        Map<String, Object> out = om.convertValue(s, new TypeReference<LinkedHashMap<String, Object>>() {});
        if (out.get("plan") == null) out.put("plan", new ArrayList<>());
        if (out.get("messages") == null) out.put("messages", new ArrayList<>());
        if (out.get("usage") == null) out.put("usage", EditorUsage.defaultUsage());
        return out;
    }
}
