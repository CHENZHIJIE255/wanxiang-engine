package com.wanxiang.engine.editor.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** 编辑器 Agent 事件推送：按 draftId:sessionId 维护 SSE 连接，同时前端也可轮询 session 快照 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AgentEventHub {

    private final ObjectMapper om;
    private final Map<String, CopyOnWriteArrayList<SseEmitter>> emitters = new ConcurrentHashMap<>();

    public SseEmitter subscribe(String draftId, String sessionId) {
        String key = key(draftId, sessionId);
        // 前端同时用轮询兜底；SSE 使用有限超时并优雅回收，避免容器默认超时把正常连接记为 500 错误
        SseEmitter emitter = new SseEmitter(30L * 60L * 1000L);
        CopyOnWriteArrayList<SseEmitter> list = emitters.computeIfAbsent(key, k -> new CopyOnWriteArrayList<>());
        list.add(emitter);
        Runnable remove = () -> remove(key, emitter);
        emitter.onCompletion(remove);
        emitter.onTimeout(remove);
        emitter.onError(e -> remove(key, emitter));
        try {
            emitter.send(SseEmitter.event().name("connected").data("{\"ok\":true}"));
        } catch (Exception e) {
            remove.run();
        }
        return emitter;
    }

    public void publish(String draftId, String sessionId, Object snapshot) {
        String key = key(draftId, sessionId);
        List<SseEmitter> list = emitters.get(key);
        if (list == null || list.isEmpty()) return;
        String json;
        try {
            json = om.writeValueAsString(snapshot);
        } catch (Exception e) {
            log.warn("序列化 Agent 事件失败：{}", e.getMessage());
            return;
        }
        for (SseEmitter emitter : list) {
            try {
                emitter.send(SseEmitter.event().name("session").data(json));
            } catch (Exception e) {
                remove(key, emitter);
                try { emitter.complete(); } catch (Exception ignored) { /* 客户端已断开，忽略关闭失败 */ }
            }
        }
    }

    private void remove(String key, SseEmitter emitter) {
        CopyOnWriteArrayList<SseEmitter> list = emitters.get(key);
        if (list == null) return;
        list.remove(emitter);
        if (list.isEmpty()) emitters.remove(key, list);
    }

    private static String key(String draftId, String sessionId) {
        return draftId + ":" + sessionId;
    }
}
