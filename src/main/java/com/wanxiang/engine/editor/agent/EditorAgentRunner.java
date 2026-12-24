package com.wanxiang.engine.editor.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.ai.LlmMessage;
import com.wanxiang.engine.ai.LlmResult;
import com.wanxiang.engine.ai.LlmRuntimeConfig;
import com.wanxiang.engine.ai.LlmService;
import com.wanxiang.engine.ai.LlmToolChatResult;
import com.wanxiang.engine.editor.draft.DraftMentionService;
import com.wanxiang.engine.editor.draft.DraftService;
import com.wanxiang.engine.editor.prompt.EditorContextPromptBuilder;
import com.wanxiang.engine.editor.prompt.EditorMessageFactory;
import com.wanxiang.engine.editor.prompt.EditorNativeHistoryBuilder;
import com.wanxiang.engine.editor.prompt.EditorSystemPromptBuilder;
import com.wanxiang.engine.editor.protocol.ActionKind;
import com.wanxiang.engine.editor.protocol.EditorResultAdapter;
import com.wanxiang.engine.editor.protocol.ModelTurn;
import com.wanxiang.engine.editor.protocol.ParsedAction;
import com.wanxiang.engine.editor.protocol.ToolOutcome;
import com.wanxiang.engine.editor.tools.EditorArgUtils;
import com.wanxiang.engine.editor.tools.EditorToolCatalog;
import com.wanxiang.engine.editor.tools.EditorToolDispatcher;
import com.wanxiang.engine.service.LocalLogService;
import com.wanxiang.engine.support.LogRedactor;
import dev.langchain4j.agent.tool.ToolSpecification;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 编辑器 Agent 的执行循环与单线程提交：
 * 模型调用（原生工具 / JSON 协议回退）、工具执行、阶段门禁、取消与错误收尾。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EditorAgentRunner {

    private final DraftService draftService;
    private final DraftMentionService mentionService;
    private final LlmService llm;
    private final LocalLogService localLogService;
    private final ObjectMapper om;
    private final EditorTaskExecutors taskExecutors;
    private final EditorToolDispatcher toolDispatcher;
    private final LlmRuntimeConfig runtimeConfig;

    @Value("${wanxiang.editor.agent.max-steps:60}")
    private int maxSteps = 60;

    @Value("${wanxiang.editor.max-prompt-chars:60000}")
    private int maxPromptChars = 60000;

    @Value("${wanxiang.editor.max-prompt-tokens:24000}")
    private int maxPromptTokens = 24000;

    private final Map<String, RunControl> activeRuns = new ConcurrentHashMap<>();

    private static final class RunControl {
        volatile boolean cancelRequested;
    }

    private boolean webSearchEnabledNow() {
        return runtimeConfig.isWebSearchEnabled();
    }

    private String webSearchUrlNow() {
        return runtimeConfig.getWebSearchUrl();
    }

    void submitRun(String draftId, String sessionId, EditorSessionService sessions) {
        String key = sessions.runKey(draftId, sessionId);
        RunControl control = new RunControl();
        activeRuns.put(key, control);
        try {
            taskExecutors.agentExecutor().submit(() -> runAgent(draftId, sessionId, control, sessions));
        } catch (Exception e) {
            activeRuns.remove(key);
            synchronized (sessions.lockFor(draftId, sessionId)) {
                AgentSession s = sessions.load(draftId, sessionId);
                s.setStatus("error");
                s.setLastError("Failed to start task: " + e.getMessage());
                sessions.appendStatusMessage(s, "Failed to start task: " + e.getMessage());
                try {
                    sessions.save(s);
                } catch (Exception saveErr) {
                    log.warn("保存启动失败会话状态失败：{}/{}（{}）", draftId, sessionId, saveErr.getMessage());
                }
                sessions.publish(draftId, sessionId, s);
            }
            throw new IllegalStateException("Failed to start chat task: " + e.getMessage(), e);
        }
    }

    boolean requestCancel(String draftId, String sessionId, EditorSessionService sessions) {
        RunControl control = activeRuns.get(sessions.runKey(draftId, sessionId));
        if (control == null) return false;
        control.cancelRequested = true;
        return true;
    }

    private void runAgent(String draftId, String sessionId, RunControl control, EditorSessionService sessions) {
        String key = sessions.runKey(draftId, sessionId);
        EditorRunState state = new EditorRunState();
        try {
            state.runStartRevision = draftService.readMeta(draftId).getRevision();
            AgentSession initialSession = sessions.load(draftId, sessionId);
            List<Map<String, Object>> initialPlan = initialSession.getPlan() == null ? List.of() : initialSession.getPlan();
            for (Map<String, Object> p : initialPlan) {
                if ("in_progress".equals(String.valueOf(p.get("status")))) {
                    state.gateStageId = String.valueOf(p.get("id"));
                    state.gateStageTitle = String.valueOf(p.get("title") == null ? "" : p.get("title"));
                    break;
                }
            }
            if (state.gateStageId == null) {
                for (Map<String, Object> p : initialPlan) {
                    if ("pending".equals(String.valueOf(p.get("status")))) {
                        state.gateStageId = String.valueOf(p.get("id"));
                        state.gateStageTitle = String.valueOf(p.get("title") == null ? "" : p.get("title"));
                        break;
                    }
                }
            }
            state.nativeTools = llm.supportsNativeTools();
            while (true) {
                if (control.cancelRequested) {
                    finishCancelled(draftId, sessionId, sessions);
                    return;
                }
                if (state.step >= Math.max(1, maxSteps)) {
                    finishError(draftId, sessionId,
                            "Reached the per-turn tool step limit (" + maxSteps + "); send another message to continue.", sessions);
                    return;
                }
                AgentSession snapshot = loadSessionSnapshot(draftId, sessionId, control, sessions);
                if (snapshot == null) return;
                long t0 = System.nanoTime();
                ModelTurn modelTurn = null;
                if (state.nativeTools) {
                    try {
                        String systemPrompt = EditorSystemPromptBuilder.build(draftService, draftId, true, webSearchEnabledNow());
                        List<LlmMessage> messages = new ArrayList<>(EditorNativeHistoryBuilder.build(snapshot, maxPromptTokens, maxPromptChars, om));
                        messages.add(LlmMessage.user(EditorContextPromptBuilder.build(draftService, mentionService, draftId, snapshot, state.stageGateDone, state.gateStageTitle)));
                        List<ToolSpecification> toolSpecs = EditorToolCatalog.specs(webSearchEnabledNow());
                        LlmToolChatResult nativeResult = llm.chatWithTools(systemPrompt, messages, toolSpecs, "editor");
                        modelTurn = EditorResultAdapter.fromNativeResult(om, nativeResult);
                    } catch (Exception nativeErr) {
                        log.warn("编辑器 Agent 原生工具调用不可用/失败，本会话回退 JSON 协议：{}", nativeErr.getMessage());
                        state.nativeTools = false;
                    }
                }
                if (modelTurn == null) {
                    try {
                        String systemPrompt = EditorSystemPromptBuilder.build(draftService, draftId, false, webSearchEnabledNow());
                        String userPrompt = EditorContextPromptBuilder.buildAgentPrompt(draftService, mentionService, om, draftId, snapshot, state.stageGateDone, state.gateStageTitle, maxPromptTokens, maxPromptChars);
                        LlmResult result = llm.chatDetailed(systemPrompt, userPrompt, "editor");
                        modelTurn = EditorResultAdapter.fromJsonResult(om, result);
                    } catch (Exception llmErr) {
                        throw new IllegalStateException("Model call failed: " + llmErr.getMessage(), llmErr);
                    }
                }
                long elapsedMs = (System.nanoTime() - t0) / 1_000_000L;
                if (control.cancelRequested) {
                    finishCancelled(draftId, sessionId, sessions);
                    return;
                }
                synchronized (sessions.lockFor(draftId, sessionId)) {
                    AgentSession s = sessions.load(draftId, sessionId);
                    EditorUsage.addUsage(s, modelTurn.promptTokens(), modelTurn.completionTokens(), elapsedMs);
                    sessions.save(s);
                }
                List<ParsedAction> actions = modelTurn.actions();
                actionsLoop:
                for (ParsedAction action : actions) {
                    boolean gateBlocked = false;
                    synchronized (sessions.lockFor(draftId, sessionId)) {
                        AgentSession s = sessions.load(draftId, sessionId);
                        if (action.kind == ActionKind.TOOL && state.stageGateDone) {
                            state.gateBlocks++;
                            Map<String, Object> callMsg = EditorMessageFactory.message("assistant", "tool_call",
                                    action.thought == null ? "" : action.thought, action.tool, action.args, null);
                            EditorResultAdapter.attachToolCallId(callMsg, action.callId);
                            EditorMessageFactory.ensureMessages(s).add(callMsg);
                            if (state.gateBlocks >= 3) {
                                String fallback = "Stage \"" + state.gateStageTitle + "\" is complete. Please review the changes and confirm to continue to the next stage.";
                                EditorMessageFactory.ensureMessages(s).add(EditorMessageFactory.withRevisionRange(draftService, draftId,
                                        EditorMessageFactory.message("assistant", "final", fallback, null, null, null), state.runStartRevision));
                                s.setStatus("idle");
                                s.setLastError(null);
                                sessions.save(s);
                                sessions.publish(draftId, sessionId, s);
                                return;
                            }
                            String blockMsg = "BLOCKED_BY_STAGE_GATE: stage \"" + state.gateStageTitle
                                    + "\" is complete and requires user confirmation before any further tool call. "
                                    + (state.nativeTools
                                    ? "Do not call tools now; reply with a plain-text final message summarizing this stage's results and asking the user to confirm before the next stage."
                                    : "Do not call tools now; reply with {\"type\":\"final\",\"message\":\"...\"} summarizing this stage's results and asking the user to confirm before the next stage.");
                            Map<String, Object> blockToolMsg = EditorMessageFactory.message("tool", null, blockMsg, action.tool, action.args, false);
                            EditorResultAdapter.attachToolCallId(blockToolMsg, action.callId);
                            EditorMessageFactory.ensureMessages(s).add(blockToolMsg);
                            sessions.save(s);
                            sessions.publish(draftId, sessionId, s);
                            gateBlocked = true;
                        } else if (action.kind == ActionKind.INVALID) {
                            state.invalidCount++;
                            Map<String, Object> m = EditorMessageFactory.message("assistant", "invalid", EditorArgUtils.truncate(modelTurn.rawForErrors(), 2000), null, null, null);
                            m.put("error", action.error == null ? "Invalid response format" : action.error);
                            EditorMessageFactory.ensureMessages(s).add(m);
                            if (state.invalidCount >= 3) {
                                s.setStatus("error");
                                s.setLastError("Model did not return valid agent JSON after repeated attempts");
                                sessions.appendStatusMessage(s, "Model did not return valid agent JSON after repeated attempts. You can retry or switch models.");
                                sessions.save(s);
                                sessions.publish(draftId, sessionId, s);
                                return;
                            }
                            sessions.save(s);
                            sessions.publish(draftId, sessionId, s);
                            break actionsLoop;
                        }
                        state.invalidCount = 0;
                        if (action.kind == ActionKind.FINAL) {
                            String msg = action.message == null || action.message.isBlank() ? "Done." : action.message;
                            EditorMessageFactory.ensureMessages(s).add(EditorMessageFactory.withRevisionRange(draftService, draftId,
                                    EditorMessageFactory.message("assistant", "final", msg, null, null, null), state.runStartRevision));
                            s.setStatus("idle");
                            s.setLastError(null);
                            sessions.save(s);
                            sessions.publish(draftId, sessionId, s);
                            return;
                        }
                        if (!gateBlocked) {
                            Map<String, Object> callMsg = EditorMessageFactory.message("assistant", "tool_call",
                                    action.thought == null ? "" : action.thought,
                                    action.tool, action.args, null);
                            EditorResultAdapter.attachToolCallId(callMsg, action.callId);
                            EditorMessageFactory.ensureMessages(s).add(callMsg);
                            s.setUpdatedAt(Instant.now().toString());
                            sessions.save(s);
                            sessions.publish(draftId, sessionId, s);
                        }
                    }
                    if (gateBlocked) break actionsLoop;

                    ToolOutcome outcome;
                    if (action.error != null) {
                        outcome = ToolOutcome.fail("INVALID_ARGUMENTS", action.error,
                                "Call the tool again with a valid JSON object that matches its schema.");
                    } else {
                        outcome = toolDispatcher.execute(draftId, action.tool, action.args, webSearchEnabledNow(), webSearchUrlNow(), taskExecutors.webReaderExecutor());
                    }
                    String contentForModel = EditorResultAdapter.outcomeContent(om, outcome);
                    if (!outcome.ok) {
                        String fp = action.tool + "|" + toJsonSafe(action.args) + "|" + EditorArgUtils.truncate(outcome.result, 200);
                        if (fp.equals(state.lastToolFailureFp)) {
                            state.sameToolFailureCount++;
                            contentForModel = contentForModel
                                    + "\n[LOOP_GUARD] Identical tool call and error repeated; do not retry unchanged. Change the arguments or choose a different tool.";
                        } else {
                            state.lastToolFailureFp = fp;
                            state.sameToolFailureCount = 0;
                        }
                    } else {
                        state.lastToolFailureFp = "";
                        state.sameToolFailureCount = 0;
                    }

                    synchronized (sessions.lockFor(draftId, sessionId)) {
                        AgentSession s = sessions.load(draftId, sessionId);
                        if (control.cancelRequested) {
                            finishCancelledLocked(draftId, sessionId, s, sessions);
                            return;
                        }
                        if (outcome.ask != null) {
                            Map<String, Object> askMsg = EditorMessageFactory.message("assistant", "ask",
                                    String.valueOf(outcome.ask.getOrDefault("question", "")), "ask_user", action.args, null);
                            askMsg.put("ask", outcome.ask);
                            EditorResultAdapter.attachToolCallId(askMsg, action.callId);
                            EditorMessageFactory.withRevisionRange(draftService, draftId, askMsg, state.runStartRevision);
                            EditorMessageFactory.ensureMessages(s).add(askMsg);
                            s.setStatus("waiting_user");
                            s.setLastError(null);
                            sessions.save(s);
                            sessions.publish(draftId, sessionId, s);
                            return;
                        }
                        if (outcome.plan != null) {
                            List<Map<String, Object>> plan = outcome.plan;
                            if (state.gateStageId == null && !plan.isEmpty()) {
                                String inProg = null;
                                for (Map<String, Object> p : plan) {
                                    if ("in_progress".equals(String.valueOf(p.get("status")))) {
                                        inProg = String.valueOf(p.get("id"));
                                        break;
                                    }
                                }
                                state.gateStageId = inProg != null ? inProg : String.valueOf(plan.get(0).get("id"));
                            }
                            if (state.gateStageId != null) {
                                for (Map<String, Object> p : plan) {
                                    if (state.gateStageId.equals(String.valueOf(p.get("id")))) {
                                        if (p.get("title") != null) state.gateStageTitle = String.valueOf(p.get("title"));
                                        if ("done".equals(String.valueOf(p.get("status")))) state.stageGateDone = true;
                                    }
                                }
                                if (state.stageGateDone) {
                                    for (Map<String, Object> p : plan) {
                                        if (!state.gateStageId.equals(String.valueOf(p.get("id")))
                                                && "in_progress".equals(String.valueOf(p.get("status")))) {
                                            p.put("status", "pending");
                                        }
                                    }
                                }
                            }
                            s.setPlan(plan);
                        }
                        Map<String, Object> toolMsg = EditorMessageFactory.message("tool", null,
                                EditorArgUtils.truncate(contentForModel, 12000), action.tool, action.args, outcome.ok);
                        EditorResultAdapter.attachToolCallId(toolMsg, action.callId);
                        EditorMessageFactory.ensureMessages(s).add(toolMsg);
                        sessions.save(s);
                        sessions.publish(draftId, sessionId, s);
                    }
                }
                state.step++;
            }
        } catch (Exception e) {
            String msg = safeErrorMessage(e);
            // 应用日志只记录脱敏后的消息；完整堆栈由 LocalLogService 再脱敏后写入 error 日志
            log.error("编辑器 Agent 任务失败：{}", msg);
            localLogService.error("agent", "Agent task failed: " + msg, e,
                    Map.of("draftId", draftId, "sessionId", sessionId));
            try {
                finishError(draftId, sessionId, msg, sessions);
            } catch (Exception stateErr) {
                log.warn("写入 Agent 失败状态失败：{}/{}（{}）", draftId, sessionId, stateErr.getMessage());
            }
        } finally {
            activeRuns.remove(key, control);
            try {
                AgentSession s = sessions.load(draftId, sessionId);
                sessions.publish(draftId, sessionId, s);
            } catch (Exception publishErr) {
                log.warn("发布 Agent 会话状态失败：{}/{}（{}）", draftId, sessionId, publishErr.getMessage());
            }
        }
    }

    private String safeErrorMessage(Throwable e) {
        String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        String key = null;
        try {
            LlmRuntimeConfig.Settings s = runtimeConfig == null ? null : runtimeConfig.current();
            key = s == null ? null : s.getApiKey();
        } catch (Exception ignored) {
            // best-effort：取不到 API key 时仍使用通用脱敏规则
        }
        return LogRedactor.redact(msg, key);
    }

    private AgentSession loadSessionSnapshot(String draftId, String sessionId, RunControl control, EditorSessionService sessions) {
        synchronized (sessions.lockFor(draftId, sessionId)) {
            if (control.cancelRequested) {
                finishCancelledLocked(draftId, sessionId, sessions.load(draftId, sessionId), sessions);
                return null;
            }
            AgentSession s = sessions.load(draftId, sessionId);
            return om.convertValue(s, AgentSession.class);
        }
    }

    private void finishCancelled(String draftId, String sessionId, EditorSessionService sessions) {
        synchronized (sessions.lockFor(draftId, sessionId)) {
            finishCancelledLocked(draftId, sessionId, sessions.load(draftId, sessionId), sessions);
        }
    }

    private void finishCancelledLocked(String draftId, String sessionId, AgentSession s, EditorSessionService sessions) {
        sessions.appendStatusMessage(s, "Task cancelled.");
        s.setStatus("cancelled");
        s.setLastError("Cancelled by user");
        try {
            sessions.save(s);
        } catch (Exception saveErr) {
            log.warn("保存取消会话状态失败：{}/{}（{}）", draftId, sessionId, saveErr.getMessage());
        }
        sessions.publish(draftId, sessionId, s);
    }

    private void finishError(String draftId, String sessionId, String error, EditorSessionService sessions) {
        synchronized (sessions.lockFor(draftId, sessionId)) {
            AgentSession s = sessions.load(draftId, sessionId);
            s.setStatus("error");
            s.setLastError(error);
            sessions.appendStatusMessage(s, "Agent error: " + error);
            sessions.save(s);
            sessions.publish(draftId, sessionId, s);
        }
    }

    private String toJsonSafe(Object value) {
        try {
            return om.writeValueAsString(value == null ? Map.of() : value);
        } catch (Exception e) {
            return "{}";
        }
    }
}
