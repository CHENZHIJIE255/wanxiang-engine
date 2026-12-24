package com.wanxiang.engine.editor.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.editor.draft.DraftMentionService;
import com.wanxiang.engine.editor.draft.DraftMeta;
import com.wanxiang.engine.editor.draft.DraftService;
import com.wanxiang.engine.editor.prompt.EditorMessageFactory;
import com.wanxiang.engine.i18n.ResourceMessages;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 编辑器 Agent 会话 CRUD、状态流转、发送/重试/取消与事件发布。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EditorSessionService {

    private final DraftService draftService;
    private final DraftMentionService mentionService;
    private final AgentEventHub eventHub;
    private final ScenarioRuntimePaths runtimePaths;
    private final ObjectMapper om;
    private final EditorAgentRunner runner;

    private final Map<String, Object> locks = new ConcurrentHashMap<>();

    // ================= 会话 CRUD =================

    public List<Map<String, Object>> listSessions(String draftId) {
        return EditorSessionStore.listSessions(draftService, om, draftId);
    }

    public Map<String, Object> createSession(String draftId, String title) {
        draftService.readMeta(draftId);
        String id = EditorSessionStore.newSessionId();
        synchronized (lockFor(draftId, id)) {
            AgentSession s = new AgentSession();
            s.setId(id);
            s.setDraftId(draftId);
            String t = title == null ? "" : title.trim();
            if (t.isEmpty()) {
                DraftMeta meta = draftService.readMeta(draftId);
                t = ResourceMessages.get("editor", meta.getLanguage(), "session.default_title");
            }
            s.setTitle(t.length() > 80 ? t.substring(0, 80) : t);
            String now = Instant.now().toString();
            s.setCreatedAt(now);
            s.setUpdatedAt(now);
            s.setStatus("idle");
            s.setUsage(EditorUsage.defaultUsage());
            save(s);
            Map<String, Object> snap = snapshot(s);
            eventHub.publish(draftId, id, snap);
            return snap;
        }
    }

    public Map<String, Object> getSession(String draftId, String sessionId) {
        synchronized (lockFor(draftId, sessionId)) {
            return snapshot(load(draftId, sessionId));
        }
    }

    public void deleteSession(String draftId, String sessionId) {
        runner.requestCancel(draftId, sessionId, this);
        synchronized (lockFor(draftId, sessionId)) {
            Path f = EditorSessionStore.sessionFile(draftService, runtimePaths, draftId, sessionId);
            if (!draftService.fileStore().isRegularFile(f)) throw new IllegalArgumentException("Session not found: " + sessionId);
            try {
                draftService.fileStore().deleteIfExists(f);
            } catch (Exception e) {
                throw new IllegalStateException("Failed to delete session: " + e.getMessage(), e);
            }
        }
    }

    public Map<String, Object> sendMessage(String draftId, String sessionId, String message) {
        return sendMessage(draftId, sessionId, message, null);
    }

    public Map<String, Object> sendMessage(String draftId, String sessionId, String message, Object mentions) {
        String text = message == null ? "" : message.trim();
        List<Map<String, Object>> cleanMentions = mentionService.sanitizeMentions(mentions);
        if (text.isEmpty() && cleanMentions.isEmpty()) throw new IllegalArgumentException("Message is required");
        DraftMeta meta = draftService.readMeta(draftId);
        synchronized (lockFor(draftId, sessionId)) {
            AgentSession s = load(draftId, sessionId);
            if ("running".equals(s.getStatus())) {
                throw new IllegalStateException("This chat task is already running; wait for it to finish or cancel it first");
            }
            Map<String, Object> userMsg = EditorMessageFactory.message("user", null, text, null, null, null);
            if (!cleanMentions.isEmpty()) userMsg.put("mentions", cleanMentions);
            EditorMessageFactory.ensureMessages(s).add(userMsg);
            if (s.getTitle() == null || s.getTitle().isBlank() || EditorSessionStore.isDefaultTitle(s.getTitle())) {
                String defaultTitle = ResourceMessages.get("editor", meta.getLanguage(), "session.default_title");
                String t = text.isEmpty() ? cleanMentions.stream().map(m -> "@" + m.get("type")).reduce((a, b) -> a + " " + b).orElse(defaultTitle)
                        : text.replaceAll("\\s+", " ");
                s.setTitle(t.length() > 40 ? t.substring(0, 40) : t);
            }
            s.setStatus("running");
            s.setLastError(null);
            save(s);
            eventHub.publish(draftId, sessionId, snapshot(s));
        }
        runner.submitRun(draftId, sessionId, this);
        return getSession(draftId, sessionId);
    }

    public Map<String, Object> retry(String draftId, String sessionId) {
        draftService.readMeta(draftId);
        synchronized (lockFor(draftId, sessionId)) {
            AgentSession s = load(draftId, sessionId);
            if ("running".equals(s.getStatus())) {
                throw new IllegalStateException("This chat task is already running; wait for it to finish or cancel it first");
            }
            boolean hasUser = EditorMessageFactory.ensureMessages(s).stream().anyMatch(m -> "user".equals(m.get("role")));
            if (!hasUser) throw new IllegalArgumentException("No user message to retry");
            s.setStatus("running");
            s.setLastError(null);
            save(s);
            publish(draftId, sessionId, s);
        }
        runner.submitRun(draftId, sessionId, this);
        return getSession(draftId, sessionId);
    }

    public Map<String, Object> cancel(String draftId, String sessionId) {
        if (!runner.requestCancel(draftId, sessionId, this)) {
            synchronized (lockFor(draftId, sessionId)) {
                AgentSession s = load(draftId, sessionId);
                if ("running".equals(s.getStatus())) {
                    appendStatusMessage(s, "Task cancelled.");
                    s.setStatus("cancelled");
                    s.setLastError("Cancelled by user");
                    save(s);
                    publish(draftId, sessionId, s);
                }
            }
        }
        return getSession(draftId, sessionId);
    }

    /** 服务重启后把残留 running 会话标记为错误，用户可点重试 */
    @EventListener(ApplicationReadyEvent.class)
    public void recoverInterruptedSessions() {
        EditorSessionStore.recoverInterrupted(draftService, runtimePaths, om);
    }

    // ================= 内部共享访问 =================

    Object lockFor(String draftId, String sessionId) {
        return locks.computeIfAbsent(runKey(draftId, sessionId), k -> new Object());
    }

    String runKey(String draftId, String sessionId) {
        return draftId + ":" + sessionId;
    }

    AgentSession load(String draftId, String sessionId) {
        return EditorSessionStore.load(draftService, runtimePaths, om, draftId, sessionId);
    }

    void save(AgentSession s) {
        EditorSessionStore.save(draftService, runtimePaths, om, s);
    }

    Map<String, Object> snapshot(AgentSession s) {
        return EditorSessionStore.snapshot(om, s);
    }

    void publish(String draftId, String sessionId, AgentSession s) {
        eventHub.publish(draftId, sessionId, snapshot(s));
    }

    void appendStatusMessage(AgentSession s, String content) {
        Map<String, Object> m = EditorMessageFactory.message("assistant", "error", content, null, null, null);
        EditorMessageFactory.ensureMessages(s).add(m);
    }
}
