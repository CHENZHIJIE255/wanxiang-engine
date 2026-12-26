package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.combat.CombatStartProposal;
import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.domain.state.GameMode;
import com.wanxiang.engine.domain.state.GameSessionState;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.LocalLogService;
import com.wanxiang.engine.service.combat.CombatInitiatorService;
import com.wanxiang.engine.service.combat.CombatLoopService;
import com.wanxiang.engine.service.coordination.ApplicationCoordinator;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.service.secret.SecretAccessAudit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;

/**
 * 回合流水线编排：全局串行锁、阶段顺序、短事务落库、SSE 阶段事件与响应组装。
 * 具体模型/校验逻辑分别由事实、角色、叙事、记录审校阶段服务承担。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TurnPipeline {

    public static final String SLOT = "slot1";

    private final SaveStateStore saveStateStore;
    private final ObjectMapper om;
    private final LocalLogService localLogService;
    private final TurnSnapshotService turnSnapshotService;
    private final TurnApplyService turnApplyService;
    private final TurnFactStageService factStageService;
    private final TurnCharacterStageService characterStageService;
    private final TurnNarrativeStageService narrativeStageService;
    private final TurnReviewStageService reviewStageService;
    private final TurnResetService resetService;
    private final TurnSummaryService summaryService;
    private final TurnResponseAssembler responseAssembler;
    private final ApplicationCoordinator coordinator;
    private final SecretAccessAudit secretAccessAudit;
    private final CombatInitiatorService combatInitiatorService;
    private final CombatLoopService combatLoopService;
    private volatile boolean turnRunning = false;

    /** 当前是否正在执行一个回合（供页面刷新/重进后等待上一回合完成） */
    public boolean isTurnRunning() {
        return turnRunning;
    }

    /**
     * 回合入口：串行锁包住整个回合；
     * LLM 调用与数据库事务分离（事务外准备上下文/调模型，短事务内应用状态并落盘）。
     */
    public Map<String, Object> run(String input) throws Exception {
        return run(input, TurnListener.NONE);
    }

    /** 带进度监听的回合入口（SSE 流式接口使用；旧调用方传 TurnListener.NONE 即可） */
    public Map<String, Object> run(String input, TurnListener listener) throws Exception {
        return coordinator.withTurnLock(() -> {
            turnRunning = true;
            try {
                return runLocked(input, listener);
            } finally {
                turnRunning = false;
            }
        });
    }

    private Map<String, Object> runLocked(String input, TurnListener listener) throws Exception {
        TurnListener l = listener == null ? TurnListener.NONE : listener;
        long startedNanos = System.nanoTime();
        long[] stageStart = {startedNanos};
        String[] lastStage = {""};
        Map<String, Long> stageDurations = new LinkedHashMap<>();
        TurnListener trace = new TurnListener() {
            @Override
            public void onStage(String stage) {
                long now = System.nanoTime();
                if (!lastStage[0].isEmpty()) {
                    stageDurations.merge(lastStage[0], (now - stageStart[0]) / 1_000_000L, Long::sum);
                }
                lastStage[0] = stage == null ? "" : stage;
                stageStart[0] = now;
                l.onStage(stage);
            }
        };
        try {
            trace.onStage("preparing");
            SaveState snapshot = saveStateStore.find(SLOT).orElseThrow(() -> new IllegalStateException("No save found; start or import a scenario first"));
            SaveStateData snapshotData = SaveStateData.of(snapshot);
            GameSessionState session = snapshotData.gameSession();
            GameMode activeMode = session.mode();
            if (activeMode != GameMode.STORY) {
                throw new IllegalStateException("Story pipeline cannot run while game mode is " + activeMode);
            }
            long expectedModeEpoch = session.modeEpoch();
            int expectedTurnNo = snapshotData.turnNo();
            String ending = snapshotData.ending();
            if (ending != null) {
                Map<String, Object> done = new LinkedHashMap<>();
                done.put("finished", true);
                done.put("ending", ending);
                done.put("message", PromptLabels.get("turn_pipeline.001") + ending + PromptLabels.get("turn_pipeline.002"));
                return done;
            }

            // 确保当前回合有可回滚基线（旧存档首次进入新版本时也补建当前快照）
            turnSnapshotService.ensureSnapshotForCurrentTurn();

            // prepare 阶段使用显式工作副本：所有清理/秘密暴露合并只影响提示词视图，不隐式修改基线实体
            TurnWorkingState working = TurnWorkingState.promptCopyOf(snapshot, om);
            SaveState promptState = working.state();
            trace.onStage("facts");
            TurnFactStageService.Result fact = factStageService.run(promptState, input);
            Optional<CombatStartProposal> playerCombat = combatInitiatorService.fromFactOut(promptState, fact.factOut());
            if (playerCombat.isPresent()) {
                return startCombatFromProposal(playerCombat.get(), "player");
            }
            trace.onStage("characters");
            TurnCharacterStageService.Result characters = characterStageService.run(promptState, input, fact);
            Optional<CombatStartProposal> agentCombat = combatInitiatorService.fromContributions(
                    promptState, characters.agentStage().contributions(), characters.facts());
            if (agentCombat.isPresent()) {
                return startCombatFromProposal(agentCombat.get(), "agent");
            }
            trace.onStage("narrative");
            TurnNarrativeStageService.Draft narrative = narrativeStageService.generate(
                    promptState, input, fact, characters);
            trace.onStage("state");
            var deltas = reviewStageService.recordAndMerge(
                    promptState, input, narrative.narration(), fact, characters);
            trace.onStage("review");
            TurnReviewStageService.Result reviewed = reviewStageService.reviewAndPatch(
                    promptState, input, fact, characters, narrative, deltas);

            TurnDraft draft = new TurnDraft(fact.context(), fact.lookups(), reviewed.facts(),
                    reviewed.narration(), reviewed.optionsNode(), reviewed.deltas(),
                    characters.agentStage().contributions(), characters.secretExposures(), fact.secretClaims(),
                    characters.agentStage().accessEntries());
            trace.onStage("apply");
            TurnCommit commit = new TurnCommit(GameMode.STORY, expectedModeEpoch, null, expectedTurnNo, input, draft);
            TurnApplied applied = coordinator.inTransaction(() -> turnApplyService.apply(commit));
            // 秘密访问审计只在回合成功提交后落盘；prepare/失败回合不污染 secrets 运行时文件
            secretAccessAudit.recordEntries(draft.secretAccessEntries());
            summaryService.summarizeIfNeeded(applied.turnNo());
            turnSnapshotService.captureCurrentSnapshot();
            long now = System.nanoTime();
            if (!lastStage[0].isEmpty()) stageDurations.put(lastStage[0], (now - stageStart[0]) / 1_000_000L);
            try {
                localLogService.activity("turn", "turn_complete", Map.of(
                        "turnNo", applied.turnNo(),
                        "durationMs", (now - startedNanos) / 1_000_000L,
                        "stages", stageDurations));
            } catch (Exception ignored) {
                // 活动日志写失败不能影响回合成功返回
            }
            return responseAssembler.assemble(snapshot, draft, applied);
        } catch (Exception e) {
            long now = System.nanoTime();
            try {
                localLogService.warn("turn", "turn_failed: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()),
                        Map.of("durationMs", (now - startedNanos) / 1_000_000L, "stages", stageDurations));
            } catch (Exception ignored) {
                // 失败日志写失败不能覆盖原始异常
            }
            throw e;
        }
    }

    /**
     * 战斗触发：不提交本回合故事草稿、不推进 turnNo，直接进入 COMBAT；
     * 整场战斗结束时由 finishCombat 统一推进一次外层 turnNo 并写结果事件/记忆。
     */
    private Map<String, Object> startCombatFromProposal(CombatStartProposal proposal, String source) {
        CombatState combat = combatLoopService.startCombat(proposal);
        try {
            localLogService.activity("turn", "combat_started", Map.of(
                    "encounterId", combat.encounterId(),
                    "initiatorId", proposal.initiatorId(),
                    "source", source));
        } catch (Exception ignored) {
            // 活动日志失败不影响进入战斗
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("combatStarted", true);
        out.put("combat", combat);
        out.put("options", List.of());
        return out;
    }

    /** 兼容旧调用方：委托应用协调端口持有全局串行锁。 */
    public <T> T withTurnLock(Callable<T> action) throws Exception {
        return coordinator.withTurnLock(action);
    }

    /** 重置存档：清空动态表，回到入口时刻与第一个节点 */
    public Map<String, Object> reset() {
        java.util.concurrent.atomic.AtomicReference<Map<String, Object>> result = new java.util.concurrent.atomic.AtomicReference<>();
        coordinator.runWithTurnLock(() -> {
            result.set(coordinator.inTransaction(() -> resetService.resetBody()));
            turnSnapshotService.resetAndCaptureCurrent();
        });
        return result.get();
    }

    /** 回滚到前 steps 个回合（线性历史，默认最多 10 步，受 wanxiang.rollback.max-steps 控制） */
    public Map<String, Object> rollback(int steps) throws Exception {
        return coordinator.withTurnLock(() -> turnSnapshotService.rollback(steps));
    }

    public Map<String, Object> snapshotInfo() {
        return turnSnapshotService.info();
    }

    /** reset / 剧本导入后刷新 turn0 快照 */
    public void resetSnapshotsAndCaptureCurrent() {
        turnSnapshotService.resetAndCaptureCurrent();
    }

    /** 清理当前局的秘密运行时文件与 prompt 审计（reset / 剧本导入成功时调用） */
    public void resetRuntimeArtifacts() {
        resetService.resetRuntimeArtifacts();
    }
}
