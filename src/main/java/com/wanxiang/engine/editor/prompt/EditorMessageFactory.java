package com.wanxiang.engine.editor.prompt;
import com.wanxiang.engine.editor.agent.AgentService;
import com.wanxiang.engine.editor.agent.AgentSession;
import com.wanxiang.engine.editor.draft.DraftService;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** 编辑器 Agent 会话消息装配，从 AgentService 抽离。 */
public final class EditorMessageFactory {

    private EditorMessageFactory() {}

    public static java.util.List<Map<String, Object>> ensureMessages(AgentSession s) {
        if (s.getMessages() == null) s.setMessages(new java.util.ArrayList<>());
        return s.getMessages();
    }

    public static Map<String, Object> withRevisionRange(DraftService draftService, String draftId,
                                                 Map<String, Object> msg, int fromRevision) {
        try {
            int toRevision = draftService.readMeta(draftId).getRevision();
            if (toRevision > fromRevision) {
                msg.put("diffFrom", fromRevision);
                msg.put("diffTo", toRevision);
            }
        } catch (Exception ignored) {
            // best-effort：无法读取修订号时仍返回消息
        }
        return msg;
    }

    public static Map<String, Object> message(String role, String kind, String content, String tool,
                                       Map<String, Object> args, Boolean ok) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", "m_" + UUID.randomUUID().toString().substring(0, 8));
        m.put("role", role);
        if (kind != null) m.put("kind", kind);
        m.put("content", content == null ? "" : content);
        if (tool != null) m.put("tool", tool);
        if (args != null) m.put("args", args);
        if (ok != null) m.put("ok", ok);
        m.put("time", Instant.now().toString());
        return m;
    }
}
