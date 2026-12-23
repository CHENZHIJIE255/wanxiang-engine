package com.wanxiang.engine.editor.agent;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/** 编辑器 AI Agent 对外入口门面，具体会话流转与执行循环分别由 EditorSessionService / EditorAgentRunner 承担。 */
@Service
@RequiredArgsConstructor
public class AgentService {

    private final EditorSessionService sessionService;

    public List<Map<String, Object>> listSessions(String draftId) {
        return sessionService.listSessions(draftId);
    }

    public Map<String, Object> createSession(String draftId, String title) {
        return sessionService.createSession(draftId, title);
    }

    public Map<String, Object> getSession(String draftId, String sessionId) {
        return sessionService.getSession(draftId, sessionId);
    }

    public void deleteSession(String draftId, String sessionId) {
        sessionService.deleteSession(draftId, sessionId);
    }

    public Map<String, Object> sendMessage(String draftId, String sessionId, String message) {
        return sessionService.sendMessage(draftId, sessionId, message);
    }

    public Map<String, Object> sendMessage(String draftId, String sessionId, String message, Object mentions) {
        return sessionService.sendMessage(draftId, sessionId, message, mentions);
    }

    public Map<String, Object> retry(String draftId, String sessionId) {
        return sessionService.retry(draftId, sessionId);
    }

    public Map<String, Object> cancel(String draftId, String sessionId) {
        return sessionService.cancel(draftId, sessionId);
    }

    public void recoverInterruptedSessions() {
        sessionService.recoverInterruptedSessions();
    }
}
