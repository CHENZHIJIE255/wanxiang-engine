package com.wanxiang.engine.service.session;

import com.wanxiang.engine.domain.chat.ChatState;
import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.domain.state.GameMode;
import com.wanxiang.engine.domain.state.GameSessionState;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.turn.TurnPipeline;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 三循环会话切换门面：只构造提交元数据并通过 StateCommitService 落库。
 * 不直接保存 SaveState，也不直接修改 CombatState/ChatState。
 */
@Service
@RequiredArgsConstructor
public class GameSessionService {

    private final SaveStateStore saveStateStore;
    private final StateCommitService stateCommitService;

    public GameSessionState current() {
        SaveState st = saveStateStore.find(TurnPipeline.SLOT)
                .orElseThrow(() -> new IllegalStateException("No save found; start or import a scenario first"));
        return SaveStateData.of(st).gameSession();
    }

    /** 从 STORY 进入 COMBAT 并保存初始遭遇状态；不改变 turnNo。 */
    public GameSessionState startCombat(CombatState combat) {
        if (combat == null) throw new IllegalArgumentException("Combat state is required");
        if (combat.revision() != 0) throw new IllegalArgumentException("Initial combat revision must be 0");
        CommitMeta meta = snapshotMeta(GameMode.STORY, null, 0);
        return stateCommitService.commit(meta, (st, data, session, m) -> {
            GameSessionState next = session.enterCombat(combat.encounterId());
            data.chatState(null);
            data.combatState(combat);
            data.gameSession(next);
            return next;
        });
    }

    /** 战斗中提交新的遭遇状态；roundNo、revision、active encounter 必须匹配。 */
    public CombatState updateCombatState(CombatState combat, int expectedRoundNo, long expectedRevision) {
        if (combat == null) throw new IllegalArgumentException("Combat state is required");
        GameSessionState snapshot = current();
        CommitMeta meta = new CommitMeta(GameMode.COMBAT, snapshot.modeEpoch(), snapshot.activeLoopId(),
                snapshotTurnNo(), expectedRevision);
        return stateCommitService.commit(meta, (st, data, session, m) -> {
            if (session.mode() != GameMode.COMBAT) throw new IllegalStateException("Not in COMBAT mode");
            if (!combat.encounterId().equals(session.activeEncounterId())) {
                throw new IllegalStateException("Active encounter mismatch");
            }
            CombatState existing = data.combatState();
            if (existing == null) throw new IllegalStateException("Combat state is missing");
            if (existing.roundNo() != expectedRoundNo) {
                throw new IllegalStateException("Stale combat round: expected=" + expectedRoundNo
                        + ", current=" + existing.roundNo());
            }
            if (existing.revision() != m.expectedRevision()) {
                throw new IllegalStateException("Stale combat revision: expected=" + m.expectedRevision()
                        + ", current=" + existing.revision());
            }
            if (combat.revision() != existing.revision()) {
                throw new IllegalStateException("Combat state revision mismatch");
            }
            if (combat.roundNo() < existing.roundNo()) {
                throw new IllegalArgumentException("Combat round cannot move backwards");
            }
            CombatState committed = combat.withRevision(existing.revision() + 1);
            data.combatState(committed);
            return committed;
        });
    }

    /** 从 STORY 进入 CHAT 并保存初始聊天会话；不改变 turnNo。 */
    public GameSessionState startChat(ChatState chat) {
        if (chat == null) throw new IllegalArgumentException("Chat state is required");
        if (chat.revision() != 0) throw new IllegalArgumentException("Initial chat revision must be 0");
        CommitMeta meta = snapshotMeta(GameMode.STORY, null, 0);
        return stateCommitService.commit(meta, (st, data, session, m) -> {
            GameSessionState next = session.enterChat(chat.chatId());
            data.combatState(null);
            data.chatState(chat);
            data.gameSession(next);
            return next;
        });
    }

    /** 聊天内部提交新会话状态；messageNo、revision、active chat 必须匹配。 */
    public ChatState updateChatState(ChatState chat, int expectedMessageNo, long expectedRevision) {
        if (chat == null) throw new IllegalArgumentException("Chat state is required");
        GameSessionState snapshot = current();
        CommitMeta meta = new CommitMeta(GameMode.CHAT, snapshot.modeEpoch(), snapshot.activeLoopId(),
                snapshotTurnNo(), expectedRevision);
        return stateCommitService.commit(meta, (st, data, session, m) -> {
            if (session.mode() != GameMode.CHAT) throw new IllegalStateException("Not in CHAT mode");
            if (!chat.chatId().equals(session.activeChatId())) {
                throw new IllegalStateException("Active chat mismatch");
            }
            ChatState existing = data.chatState();
            if (existing == null) throw new IllegalStateException("Chat state is missing");
            if (existing.messageNo() != expectedMessageNo) {
                throw new IllegalStateException("Stale chat message: expected=" + expectedMessageNo
                        + ", current=" + existing.messageNo());
            }
            if (existing.revision() != m.expectedRevision()) {
                throw new IllegalStateException("Stale chat revision: expected=" + m.expectedRevision()
                        + ", current=" + existing.revision());
            }
            if (chat.revision() != existing.revision()) {
                throw new IllegalStateException("Chat state revision mismatch");
            }
            if (chat.messageNo() < existing.messageNo()) {
                throw new IllegalArgumentException("Chat messageNo cannot move backwards");
            }
            ChatState committed = chat.withRevision(existing.revision() + 1);
            data.chatState(committed);
            return committed;
        });
    }

    private CommitMeta snapshotMeta(GameMode expectedMode, String activeLoopId, long expectedRevision) {
        SaveState st = saveStateStore.find(TurnPipeline.SLOT)
                .orElseThrow(() -> new IllegalStateException("No save found; start or import a scenario first"));
        SaveStateData data = SaveStateData.of(st);
        GameSessionState session = data.gameSession();
        return new CommitMeta(expectedMode, session.modeEpoch(), activeLoopId, data.turnNo(), expectedRevision);
    }

    private int snapshotTurnNo() {
        SaveState st = saveStateStore.find(TurnPipeline.SLOT)
                .orElseThrow(() -> new IllegalStateException("No save found; start or import a scenario first"));
        return SaveStateData.of(st).turnNo();
    }
}
