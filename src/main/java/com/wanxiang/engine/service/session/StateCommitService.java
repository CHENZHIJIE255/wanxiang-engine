package com.wanxiang.engine.service.session;

import com.wanxiang.engine.domain.state.GameSessionState;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.coordination.ApplicationCoordinator;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.state.SaveStateSchema;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.turn.TurnPipeline;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 引擎内部状态提交唯一入口：统一串行锁、短事务、模式/epoch/活动循环/回合栅栏。
 * 具体领域 handler 只做状态转换，不自行开锁、开事务或直接保存。
 */
@Service
@RequiredArgsConstructor
public class StateCommitService {

    @FunctionalInterface
    public interface CommitHandler<T> {
        T apply(SaveState state, SaveStateData data, GameSessionState session, CommitMeta meta);
    }

    private final SaveStateStore saveStateStore;
    private final ApplicationCoordinator coordinator;

    public <T> T commit(CommitMeta meta, CommitHandler<T> handler) {
        if (meta == null) throw new IllegalArgumentException("Commit metadata is required");
        if (handler == null) throw new IllegalArgumentException("Commit handler is required");
        AtomicReference<T> result = new AtomicReference<>();
        coordinator.runWithTurnLock(() -> result.set(coordinator.inTransaction(() -> {
            SaveState st = saveStateStore.find(TurnPipeline.SLOT)
                    .orElseThrow(() -> new IllegalStateException("No save found; start or import a scenario first"));
            SaveStateSchema.normalize(st);
            SaveStateData data = SaveStateData.of(st);
            GameSessionState session = data.gameSession();
            if (session.mode() != meta.mode()) {
                throw new IllegalStateException("Game mode mismatch: commit=" + meta.mode() + ", save=" + session.mode());
            }
            if (session.modeEpoch() != meta.expectedModeEpoch()) {
                throw new IllegalStateException("Stale loop commit: expectedModeEpoch=" + meta.expectedModeEpoch()
                        + ", currentModeEpoch=" + session.modeEpoch());
            }
            if (!Objects.equals(session.activeLoopId(), meta.activeLoopId())) {
                throw new IllegalStateException("Stale loop commit: activeLoopId mismatch");
            }
            if (data.turnNo() != meta.expectedTurnNo()) {
                throw new IllegalStateException("Stale turn commit: expectedTurnNo=" + meta.expectedTurnNo()
                        + ", currentTurnNo=" + data.turnNo());
            }
            T out = handler.apply(st, data, session, meta);
            saveStateStore.save(st);
            return out;
        })));
        return result.get();
    }
}
