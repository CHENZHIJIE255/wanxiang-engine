package com.wanxiang.engine.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.ai.LlmRuntimeConfig;
import com.wanxiang.engine.service.turn.TurnListener;
import com.wanxiang.engine.service.turn.TurnPipeline;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/** 回合执行与回滚入口：同步/SSE 回合、状态查询、重置、回滚与快照信息。 */
@Slf4j
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class TurnController {

    private final TurnPipeline pipeline;
    private final LlmRuntimeConfig llmRuntimeConfig;
    private final ObjectMapper om;
    private final ApiInfoService apiInfoService;

    @Autowired(required = false)
    @Qualifier("applicationTaskExecutor")
    private TaskExecutor streamExecutor;

    /** 公开 API 索引：路由由 ApiInfoService 从实际映射生成 */
    @GetMapping
    public Map<String, Object> apiInfo() {
        return apiInfoService.apiInfo();
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        Map<String, Object> m = new LinkedHashMap<>();
        Map<String, Object> view = llmRuntimeConfig.publicView();
        m.put("status", "ok");
        m.put("engine", "wanxiang");
        m.put("llm", Boolean.TRUE.equals(view.get("useRealModel")) ? "openai-compatible" : "mock");
        m.put("model", view.get("model"));
        m.put("configured", view.get("configured"));
        return m;
    }

    @PostMapping("/turn")
    public Map<String, Object> turn(@RequestBody Map<String, String> body) throws Exception {
        return pipeline.run(body.getOrDefault("input", ""));
    }

    /** 进度回合：SSE 事件 stage（阶段）/ result（审校后的最终结果）/ error；叙事只在 result 中一次性返回 */
    @PostMapping(value = "/turn/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter turnStream(@RequestBody(required = false) Map<String, String> body) {
        if (pipeline.isTurnRunning()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A turn is already running");
        }
        String input = body == null ? "" : body.getOrDefault("input", "");
        SseEmitter emitter = new SseEmitter(15L * 60L * 1000L);
        AtomicBoolean open = new AtomicBoolean(true);
        java.util.function.BiConsumer<String, Object> send = (name, data) -> {
            if (!open.get()) return;
            try {
                emitter.send(SseEmitter.event().name(name).data(om.writeValueAsString(data)));
            } catch (Exception e) {
                open.set(false);
            }
        };
        emitter.onCompletion(() -> open.set(false));
        emitter.onTimeout(() -> open.set(false));
        emitter.onError(t -> open.set(false));
        TurnListener listener = new TurnListener() {
            @Override
            public void onStage(String stage) {
                send.accept("stage", Map.of("stage", stage));
            }
        };
        Runnable task = () -> {
            try {
                Map<String, Object> result = pipeline.run(input, listener);
                send.accept("result", result);
            } catch (Exception e) {
                String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                log.warn("流式回合失败：{}", msg);
                send.accept("error", Map.of("error", msg));
            } finally {
                open.set(false);
                try {
                    emitter.complete();
                } catch (Exception ignored) {
                    // 客户端已断开时 complete 可能失败，忽略
                }
            }
        };
        TaskExecutor exec = streamExecutor;
        if (exec != null) exec.execute(task);
        else task.run();
        return emitter;
    }

    @GetMapping("/turn/status")
    public Map<String, Object> turnStatus() {
        return Map.of("running", pipeline.isTurnRunning());
    }

    @PostMapping("/reset")
    public Map<String, Object> reset() {
        return pipeline.reset();
    }

    @PostMapping("/rollback")
    public Map<String, Object> rollback(@RequestBody(required = false) Map<String, Object> body) throws Exception {
        int steps = 1;
        if (body != null && body.get("steps") != null) {
            Object raw = body.get("steps");
            if (raw instanceof Number n) {
                steps = n.intValue();
            } else {
                try {
                    steps = Integer.parseInt(String.valueOf(raw).trim());
                } catch (Exception e) {
                    throw new IllegalArgumentException("steps must be a positive integer");
                }
            }
        }
        if (steps <= 0) throw new IllegalArgumentException("steps must be greater than 0");
        return pipeline.rollback(steps);
    }

    @GetMapping("/snapshots")
    public Map<String, Object> snapshots() {
        return pipeline.snapshotInfo();
    }
}
