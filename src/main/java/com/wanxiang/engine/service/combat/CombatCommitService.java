package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.actor.ActorCombatProfile;
import com.wanxiang.engine.domain.combat.CombatActionRequest;
import com.wanxiang.engine.domain.combat.CombatCommand;
import com.wanxiang.engine.domain.combat.CombatEndEvaluator;
import com.wanxiang.engine.domain.combat.CombatMemoryDraft;
import com.wanxiang.engine.domain.combat.CombatOutcome;
import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.domain.combat.CombatStateMachine;
import com.wanxiang.engine.domain.combat.CombatantState;
import com.wanxiang.engine.domain.rules.CheckResult;
import com.wanxiang.engine.domain.state.GameMode;
import com.wanxiang.engine.domain.state.GameSessionState;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.ClockService;
import com.wanxiang.engine.service.ScheduledEventService;
import com.wanxiang.engine.service.WorldIntentService;
import com.wanxiang.engine.service.rules.CheckLogStore;
import com.wanxiang.engine.service.session.CommitMeta;
import com.wanxiang.engine.service.session.StateCommitService;
import com.wanxiang.engine.service.state.ActorData;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.turn.TurnPipeline;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/** 战斗内部状态机提交入口：所有战斗指令/行动通过 StateCommitService 原子落库。 */
@Service
@RequiredArgsConstructor
public class CombatCommitService {

    private final SaveStateStore saveStateStore;
    private final StateCommitService stateCommitService;
    private final CombatActionResolver actionResolver;
    private final CheckLogStore checkLogStore;
    private final ActorStore actorStore;
    private final CombatOutcomeApplier outcomeApplier;
    private final ClockService clockService;
    private final ScheduledEventService scheduledEventService;
    private final WorldIntentService worldIntentService;

    /** 执行一条战斗内部指令并提交新 CombatState；不推进外层 turnNo。 */
    public CombatState execute(CombatCommand command, long expectedRevision) {
        if (command == null) throw new IllegalArgumentException("Combat command is required");
        SaveState snapshot = saveStateStore.find(TurnPipeline.SLOT)
                .orElseThrow(() -> new IllegalStateException("No save found; start or import a scenario first"));
        SaveStateData snapshotData = SaveStateData.of(snapshot);
        GameSessionState session = snapshotData.gameSession();
        CommitMeta meta = new CommitMeta(GameMode.COMBAT, session.modeEpoch(), session.activeLoopId(),
                snapshotData.turnNo(), expectedRevision);
        return stateCommitService.commit(meta, (state, data, current, m) -> {
            CombatState existing = requireCombatState(data, current, m.expectedRevision());
            CombatState transitioned = CombatStateMachine.apply(existing, command);
            CombatState committed = transitioned.withRevision(existing.revision() + 1);
            data.combatState(committed);
            return committed;
        });
    }

    /** 提交一次玩家/AI 行动选择：引擎在事务内校验、检定并原子应用所有效果与回合推进。 */
    public CombatState submitAction(CombatActionRequest request, long expectedRevision) {
        if (request == null) throw new IllegalArgumentException("Combat action request is required");
        SaveState snapshot = saveStateStore.find(TurnPipeline.SLOT)
                .orElseThrow(() -> new IllegalStateException("No save found; start or import a scenario first"));
        SaveStateData snapshotData = SaveStateData.of(snapshot);
        GameSessionState session = snapshotData.gameSession();
        CommitMeta meta = new CommitMeta(GameMode.COMBAT, session.modeEpoch(), session.activeLoopId(),
                snapshotData.turnNo(), expectedRevision);
        return stateCommitService.commit(meta, (state, data, current, m) -> {
            CombatState existing = requireCombatState(data, current, m.expectedRevision());
            CombatResolution resolution = actionResolver.resolve(existing, request);
            for (CheckResult check : resolution.checks()) checkLogStore.append(state, check);
            CombatState committed = resolution.state().withRevision(existing.revision() + 1);
            data.combatState(committed);
            return committed;
        });
    }

    /** 结束已满足终局条件的战斗：清 encounter、回到 STORY、外层 turnNo + 1，并返回结构化结果。 */
    public CombatOutcome finishCombat(long expectedRevision) {
        return finishCombat(expectedRevision, List.of());
    }

    /** 带已校验 AI 记忆草稿的结束提交；草稿必须已在事务外生成并通过门禁。 */
    public CombatOutcome finishCombat(long expectedRevision, List<CombatMemoryDraft> aiMemories) {
        SaveState snapshot = saveStateStore.find(TurnPipeline.SLOT)
                .orElseThrow(() -> new IllegalStateException("No save found; start or import a scenario first"));
        SaveStateData snapshotData = SaveStateData.of(snapshot);
        GameSessionState session = snapshotData.gameSession();
        CommitMeta meta = new CommitMeta(GameMode.COMBAT, session.modeEpoch(), session.activeLoopId(),
                snapshotData.turnNo(), expectedRevision);
        return stateCommitService.commit(meta, (state, data, current, m) -> {
            CombatState existing = requireCombatState(data, current, m.expectedRevision());
            CombatOutcome outcome = CombatEndEvaluator.outcomeIfEnded(existing)
                    .orElseThrow(() -> new IllegalStateException("Combat has not ended yet"));
            int nextTurn = data.turnNo() + 1;
            int elapsed = Math.max(0, existing.elapsedMinutes());
            if (elapsed > 0) clockService.advance(state, elapsed);
            data.turnNo(nextTurn);
            // 战斗内部时间在结束时统一结算到世界：威胁/意图推进一次，再触发到期日程/锚点。
            if (elapsed > 0) {
                worldIntentService.advanceThreats(state, elapsed);
                worldIntentService.advanceIntents(state, elapsed);
            }
            scheduledEventService.processDue(state, new ArrayList<>(), nextTurn);
            for (CombatantState combatant : existing.combatants()) {
                if (combatant == null) continue;
                actorStore.findById(combatant.actorId()).ifPresent(actor -> {
                    ActorData.of(actor).combatProfile(new ActorCombatProfile(
                            combatant.currentHp(), combatant.maxHp(), combatant.statusIds()));
                    actorStore.save(actor);
                });
            }
            outcomeApplier.apply(state, outcome, existing, nextTurn, aiMemories);
            data.combatState(null);
            data.gameSession(current.finishCombat());
            return outcome;
        });
    }

    private CombatState requireCombatState(SaveStateData data, GameSessionState current, long expectedRevision) {
        if (current.mode() != GameMode.COMBAT) throw new IllegalStateException("Not in COMBAT mode");
        CombatState existing = data.combatState();
        if (existing == null) throw new IllegalStateException("Combat state is missing");
        if (!existing.encounterId().equals(current.activeEncounterId())) {
            throw new IllegalStateException("Active encounter mismatch");
        }
        if (existing.revision() != expectedRevision) {
            throw new IllegalStateException("Stale combat revision: expected=" + expectedRevision
                    + ", current=" + existing.revision());
        }
        return existing;
    }
}
