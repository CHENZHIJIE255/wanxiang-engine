package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.entity.SaveState;
import com.wanxiang.engine.service.LocalLogService;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.prompt.PromptLabels;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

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
    private final PlatformTransactionManager txManager;
    private final TurnFactStageService factStageService;
    private final TurnCharacterStageService characterStageService;
    private final TurnNarrativeStageService narrativeStageService;
    private final TurnReviewStageService reviewStageService;
    private final TurnResetService resetService;
    private final TurnSummaryService summaryService;
    private final TurnResponseAssembler responseAssembler;

    private final ReentrantLock turnLock = new ReentrantLock();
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
        TurnListener l = listener == null ? TurnListener.NONE : listener;
        turnLock.lock();
        turnRunning = true;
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
            String ending = SaveStateData.of(snapshot).ending();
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
            trace.onStage("characters");
            TurnCharacterStageService.Result characters = characterStageService.run(promptState, input, fact);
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
                    characters.agentStage().contributions(), characters.secretExposures(), fact.secretClaims());
            trace.onStage("apply");
            TurnApplied applied = inTx(() -> turnApplyService.apply(input, draft));
            summaryService.summarizeIfNeeded(applied.turnNo());
            turnSnapshotService.captureCurrentSnapshot();
            long now = System.nanoTime();
            if (!lastStage[0].isEmpty()) stageDurations.put(lastStage[0], (now - stageStart[0]) / 1_000_000L);
            try {
                localLogService.activity("turn", "turn_complete", Map.of(
                        "turnNo", applied.turnNo(),
                        "durationMs", (now - startedNanos) / 1_000_000L,
                        "stages", stageDurations));
            } catch (Exception ignored) { }
            return responseAssembler.assemble(snapshot, draft, applied);
        } catch (Exception e) {
            long now = System.nanoTime();
            try {
                localLogService.warn("turn", "turn_failed: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()),
                        Map.of("durationMs", (now - startedNanos) / 1_000_000L, "stages", stageDurations));
            } catch (Exception ignored) { }
            throw e;
        } finally {
            turnRunning = false;
            turnLock.unlock();
        }
    }

    /** 供剧本导入等全局操作复用同一把串行锁 */
    public <T> T withTurnLock(Callable<T> action) throws Exception {
        turnLock.lock();
        try {
            return action.call();
        } finally {
            turnLock.unlock();
        }
    }

    private <T> T inTx(Supplier<T> action) {
        return new TransactionTemplate(txManager).execute(status -> action.get());
    }

    /** 重置存档：清空动态表，回到入口时刻与第一个节点 */
    public Map<String, Object> reset() {
        turnLock.lock();
        try {
            Map<String, Object> res = inTx(() -> resetService.resetBody());
            turnSnapshotService.resetAndCaptureCurrent();
            return res;
        } finally {
            turnLock.unlock();
        }
    }

    /** 回滚到前 steps 个回合（线性历史，默认最多 10 步，受 wanxiang.rollback.max-steps 控制） */
    public Map<String, Object> rollback(int steps) throws Exception {
        turnLock.lock();
        try {
            return turnSnapshotService.rollback(steps);
        } finally {
            turnLock.unlock();
        }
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
