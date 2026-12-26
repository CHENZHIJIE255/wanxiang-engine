package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.combat.CombatCommand;
import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.domain.combat.CombatStateMachine;
import com.wanxiang.engine.domain.state.GameMode;
import com.wanxiang.engine.domain.state.GameSessionState;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.session.CommitMeta;
import com.wanxiang.engine.service.session.StateCommitService;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.turn.TurnPipeline;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 战斗内部状态机提交入口：所有战斗指令通过 StateCommitService 原子落库。 */
@Service
@RequiredArgsConstructor
public class CombatCommitService {

    private final SaveStateStore saveStateStore;
    private final StateCommitService stateCommitService;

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
            if (current.mode() != GameMode.COMBAT) throw new IllegalStateException("Not in COMBAT mode");
            CombatState existing = data.combatState();
            if (existing == null) throw new IllegalStateException("Combat state is missing");
            if (!existing.encounterId().equals(current.activeEncounterId())) {
                throw new IllegalStateException("Active encounter mismatch");
            }
            if (existing.revision() != m.expectedRevision()) {
                throw new IllegalStateException("Stale combat revision: expected=" + m.expectedRevision()
                        + ", current=" + existing.revision());
            }
            CombatState transitioned = CombatStateMachine.apply(existing, command);
            CombatState committed = transitioned.withRevision(existing.revision() + 1);
            data.combatState(committed);
            return committed;
        });
    }
}
