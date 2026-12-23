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

    @Autowired(required = false)
    @Qualifier("applicationTaskExecutor")
    private TaskExecutor streamExecutor;

    /** 公开 API 索引：列出可用接口与调用方式 */
    @GetMapping
    public Map<String, Object> apiInfo() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", "wanxiang-engine");
        m.put("description", "万象引擎（Wanxiang Engine）本地文字跑团 TRPG 公开 API（CORS 已开放 /api/**；技术标识 wanxiang-engine）");
        Map<String, String> endpoints = new LinkedHashMap<>();
        endpoints.put("GET /api/health", "服务健康状态");
        endpoints.put("GET /api/meta", "剧本元信息：名称、节点总数、地区名与地区层级（regionParents）、结局文案");
        endpoints.put("GET /api/state", "当前存档玩家可见状态（时钟/回合/物品/角色状态/队伍状态等）");
        endpoints.put("GET /api/scene", "当前场面：第 0 回合给开场场景与参考选项；之后给上一回合叙事/选项与近期对话历史（刷新/切换后恢复页面）");
        endpoints.put("POST /api/turn", "执行一回合：JSON body {\"input\":\"你的行动\"}");
        endpoints.put("POST /api/turn/stream", "流式执行一回合（SSE）：推送 stage 阶段进度事件与审校后的最终 result（不提前推送叙事 token）；JSON body {\"input\":\"你的行动\"}");
        endpoints.put("GET /api/turn/status", "查询当前是否正在生成回合（页面刷新/重进后用于等待上一回合完成）");
        endpoints.put("GET /api/events", "事件日志");
        endpoints.put("GET /api/memories", "主角自己的记忆（不返回其他角色的私密记忆）");
        endpoints.put("GET /api/facts", "玩家已知事实/线索/物品/人物/威胁");
        endpoints.put("GET /api/impressions", "玩家视角的当前人物印象（派生只读视图，不泄露他人秘密）");
        endpoints.put("POST /api/reset", "重置本局");
        endpoints.put("POST /api/rollback", "回滚到前 N 个回合：JSON body {\"steps\":1}（默认 1，受快照上限限制）");
        endpoints.put("GET /api/snapshots", "查看当前回合与可回滚快照信息");
        endpoints.put("GET /api/saves", "列出当前剧本的命名存档槽与当前进度摘要");
        endpoints.put("POST /api/saves", "将当前进度另存为命名存档槽：JSON body {\"name\":\"存档名\"}");
        endpoints.put("POST /api/saves/{slotId}/load", "读取指定存档槽并恢复当前运行时状态");
        endpoints.put("POST /api/saves/{slotId}/rename", "重命名存档槽：JSON body {\"name\":\"新名称\"}");
        endpoints.put("POST /api/saves/{slotId}/overwrite", "用当前进度覆盖指定存档槽");
        endpoints.put("GET /api/saves/{slotId}/export", "导出单个存档槽为 zip 文件");
        endpoints.put("POST /api/saves/import", "导入存档槽 zip 文件（multipart 字段 file）");
        endpoints.put("DELETE /api/saves/{slotId}", "删除指定存档槽");
        endpoints.put("GET /api/codex", "玩家统一图鉴：已探索地区、已知派系、物品与公开人物（只返回玩家已知内容）");
        endpoints.put("GET /api/codex/regions", "玩家已探索地区图鉴（只返回已到达地区及其上级地区的公开常识）");
        endpoints.put("GET /api/scenarios", "剧本门户：列出剧本库中的全部剧本、统计与各自存档进度");
        endpoints.put("GET /api/scenarios/current", "当前活动剧本信息");
        endpoints.put("POST /api/scenarios/{id}/open", "进入/切换剧本：保存当前进度并加载目标剧本（恢复各自存档）");
        endpoints.put("POST /api/scenarios/import", "导入新剧本 zip 到剧本库（multipart 字段 file，不切换当前剧本）");
        endpoints.put("GET /api/scenarios/{id}/export", "导出剧本库中的指定剧本为 zip");
        endpoints.put("GET /api/scenario/export", "导出当前剧本为 zip");
        endpoints.put("POST /api/scenario/import", "兼容旧接口：导入剧本 zip 并替换当前剧本（会清空当前剧本存档）");
        endpoints.put("GET /api/player-card", "读取主角卡（开局自定义表单）");
        endpoints.put("POST /api/player-card", "开局第 0 回合保存自定义主角卡（运行时 override，不改静态剧本文件）");
        endpoints.put("POST /api/proposals", "玩家向 AI 角色发出劝说提议：JSON body {\"target\":\"角色名或id\",\"topic\":\"...\",\"argument\":\"...\",\"offer\":\"...\",\"suggestedGoal\":\"...\",\"suggestedSteps\":[\"...\"]}");
        endpoints.put("POST /api/proposals/{proposalId}/decision", "玩家回应角色提出的劝说提案：JSON body {\"decision\":\"accepted|conditional|rejected\",\"condition\":\"\",\"reason\":\"\"}");
        endpoints.put("POST /api/private-messages", "玩家主动发起私聊：JSON body {\"target\":\"角色名或id\",\"text\":\"...\"}");
        endpoints.put("POST /api/private-messages/{messageId}/reply", "玩家回复角色发来的私聊消息：JSON body {\"text\":\"...\"}");
        endpoints.put("GET /api/logs/errors", "查看本地错误日志（data/logs/error-YYYY-MM-DD.log）尾部");
        endpoints.put("GET /api/settings/llm", "API 设置/引导页：查看当前模型配置（API Key 脱敏，不返回明文）");
        endpoints.put("POST /api/settings/llm", "API 设置/引导页：保存模型 API Key / Base URL / Model，立即生效无需重启");
        endpoints.put("POST /api/settings/llm/test", "API 设置/引导页：测试当前模型连接");
        endpoints.put("GET /api/settings/llm/presets", "API 设置/引导页：列出内置 OpenAI 兼容提供商预设（DeepSeek/OpenAI/OpenRouter/Ollama/LM Studio 等）");
        endpoints.put("GET /api/editor/drafts", "编辑器：列出草稿（位于 scenarios/.drafts/，不属于剧本库）");
        endpoints.put("POST /api/editor/drafts", "编辑器：新建空白草稿或复制现有静态剧本（不复制存档/覆盖/秘密）");
        endpoints.put("POST /api/editor/drafts/{draftId}/validate", "编辑器：结构化校验（errors/warnings + path/field）");
        endpoints.put("POST /api/editor/drafts/{draftId}/scaffold", "编辑器：快速新建地区/派系/角色/支线（写入对应文件与 world/docs 索引）");
        endpoints.put("POST /api/editor/drafts/{draftId}/preview", "编辑器：依赖隔离运行时试玩草稿（要求 0 error）；POST /api/editor/preview/stop 退出");
        endpoints.put("POST /api/editor/drafts/{draftId}/publish", "编辑器：发布为新剧本（生成不冲突新 ID，不覆盖已有剧本/存档）");
        endpoints.put("GET /api/editor/drafts/{draftId}/sessions", "编辑器：AI Agent 会话列表（消息/计划/用量持久化）");
        endpoints.put("POST /api/editor/drafts/{draftId}/sessions/{sessionId}/messages", "编辑器：向 AI Agent 发消息（可带 @ 提及上下文 mentions，异步工具循环，SSE/轮询获取进度）");
        endpoints.put("GET /api/editor/drafts/{draftId}/mentions", "编辑器：列出 AI 对话 @ 可引用的分类与草稿细分对象");
        endpoints.put("POST /api/editor/drafts/{draftId}/tavern/import", "编辑器：导入 SillyTavern Character Card V2（PNG/JSON）或 World Info JSON（multipart 字段 file，可选 control/importBook/role）");
        endpoints.put("GET /api/editor/drafts/{draftId}/tavern/export/worldbook", "编辑器：导出草稿世界事实为 SillyTavern World Info JSON");
        endpoints.put("GET /api/editor/drafts/{draftId}/characters/{charId}/tavern-card", "编辑器：导出草稿角色为 SillyTavern Character Card V2 JSON");
        m.put("endpoints", endpoints);
        m.put("turnExample", Map.of("method", "POST", "path", "/api/turn", "body", Map.of("input", "你的行动")));
        return m;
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
