package com.wanxiang.engine.service.session;

import com.wanxiang.engine.domain.chat.ChatState;
import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.domain.state.GameMode;
import com.wanxiang.engine.domain.state.GameSessionState;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.coordination.ApplicationCoordinator;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.state.SaveStateSchema;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.turn.TurnPipeline;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.concurrent.atomic.AtomicReference;

/**
 * 三循环会话切换与内部状态保存入口。
 * 开始/更新战遇或聊天会话不推进外层 turnNo；循环结束的故事提交由共享 commit 负责。
 */
@Service
@RequiredArgsConstructor
public class GameSessionService {

    private final SaveStateStore saveStateStore;
    private final ApplicationCoordinator coordinator;

    public GameSessionState current() {
        SaveState st = saveStateStore.find(TurnPipeline.SLOT)
                .orElseThrow(() -> new IllegalStateException("No save found; start or import a scenario first"));
        return SaveStateData.of(st).gameSession();
    }

    /** 从 STORY 进入 COMBAT 并保存初始遭遇状态；不改变 turnNo。 */
    public GameSessionState startCombat(CombatState combat) {
        if (combat == null) throw new IllegalArgumentException("Combat state is required");
        AtomicReference<GameSessionState> result = new AtomicReference<>();
        coordinator.runWithTurnLock(() -> result.set(coordinator.inTransaction(() -> {
            SaveState st = loadNormalized();
            SaveStateData data = SaveStateData.of(st);
            GameSessionState next = data.gameSession().enterCombat(combat.encounterId());
            data.chatState(null);
            data.combatState(combat);
            data.gameSession(next);
            saveStateStore.save(st);
            return next;
        })));
        return result.get();
    }

    /** 战斗中保存遭遇状态；expectedRoundNo 必须匹配当前 roundNo，防止过期 round 覆盖。 */
    public CombatState updateCombatState(CombatState combat, int expectedRoundNo) {
        if (combat == null) throw new IllegalArgumentException("Combat state is required");
        AtomicReference<CombatState> result = new AtomicReference<>();
        coordinator.runWithTurnLock(() -> result.set(coordinator.inTransaction(() -> {
            SaveState st = loadNormalized();
            SaveStateData data = SaveStateData.of(st);
            GameSessionState session = data.gameSession();
            if (session.mode() != GameMode.COMBAT) {
                throw new IllegalStateException("Not in COMBAT mode");
            }
            if (!combat.encounterId().equals(session.activeEncounterId())) {
                throw new IllegalStateException("Active encounter mismatch");
            }
            CombatState existing = data.combatState();
            if (existing == null) throw new IllegalStateException("Combat state is missing");
            if (existing.roundNo() != expectedRoundNo) {
                throw new IllegalStateException("Stale combat round: expected=" + expectedRoundNo
                        + ", current=" + existing.roundNo());
            }
            if (combat.roundNo() < existing.roundNo()) {
                throw new IllegalArgumentException("Combat round cannot move backwards");
            }
            data.combatState(combat);
            saveStateStore.save(st);
            return combat;
        })));
        return result.get();
    }

    /** 从 STORY 进入 CHAT 并保存初始聊天会话；不改变 turnNo。 */
    public GameSessionState startChat(ChatState chat) {
        if (chat == null) throw new IllegalArgumentException("Chat state is required");
        AtomicReference<GameSessionState> result = new AtomicReference<>();
        coordinator.runWithTurnLock(() -> result.set(coordinator.inTransaction(() -> {
            SaveState st = loadNormalized();
            SaveStateData data = SaveStateData.of(st);
            GameSessionState next = data.gameSession().enterChat(chat.chatId());
            data.combatState(null);
            data.chatState(chat);
            data.gameSession(next);
            saveStateStore.save(st);
            return next;
        })));
        return result.get();
    }

    /** 聊天内部消息/滚动摘要保存；expectedMessageNo 必须匹配当前 messageNo，防止旧消息覆盖。 */
    public ChatState updateChatState(ChatState chat, int expectedMessageNo) {
        if (chat == null) throw new IllegalArgumentException("Chat state is required");
        AtomicReference<ChatState> result = new AtomicReference<>();
        coordinator.runWithTurnLock(() -> result.set(coordinator.inTransaction(() -> {
            SaveState st = loadNormalized();
            SaveStateData data = SaveStateData.of(st);
            GameSessionState session = data.gameSession();
            if (session.mode() != GameMode.CHAT) {
                throw new IllegalStateException("Not in CHAT mode");
            }
            if (!chat.chatId().equals(session.activeChatId())) {
                throw new IllegalStateException("Active chat mismatch");
            }
            ChatState existing = data.chatState();
            if (existing == null) throw new IllegalStateException("Chat state is missing");
            if (existing.messageNo() != expectedMessageNo) {
                throw new IllegalStateException("Stale chat message: expected=" + expectedMessageNo
                        + ", current=" + existing.messageNo());
            }
            if (chat.messageNo() < existing.messageNo()) {
                throw new IllegalArgumentException("Chat messageNo cannot move backwards");
            }
            data.chatState(chat);
            saveStateStore.save(st);
            return chat;
        })));
        return result.get();
    }

    private SaveState loadNormalized() {
        SaveState st = saveStateStore.find(TurnPipeline.SLOT)
                .orElseThrow(() -> new IllegalStateException("No save found; start or import a scenario first"));
        SaveStateSchema.normalize(st);
        return st;
    }
}
