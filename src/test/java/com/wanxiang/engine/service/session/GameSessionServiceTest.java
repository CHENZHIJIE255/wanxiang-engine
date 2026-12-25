package com.wanxiang.engine.service.session;

import com.wanxiang.engine.domain.chat.ChatMessage;
import com.wanxiang.engine.domain.chat.ChatRole;
import com.wanxiang.engine.domain.chat.ChatState;
import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.domain.combat.CombatantState;
import com.wanxiang.engine.domain.state.GameMode;
import com.wanxiang.engine.domain.state.GameSessionState;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.coordination.ApplicationCoordinator;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.state.SaveStateSchema;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.turn.TurnPipeline;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GameSessionServiceTest {

    private final Map<String, Object> raw = new LinkedHashMap<>();
    private SaveState state;
    private SaveStateStore store;
    private GameSessionService service;

    @BeforeEach
    void setUp() throws Exception {
        raw.put(SaveStateSchema.VERSION_KEY, SaveStateSchema.CURRENT_VERSION);
        raw.put("turnNo", 4);
        state = SaveState.builder().slot(TurnPipeline.SLOT).day(1).hour(8).minute(0)
                .locationId("r_home").playerId("c_hero").data(raw).build();
        store = mock(SaveStateStore.class);
        when(store.find(TurnPipeline.SLOT)).thenAnswer(inv -> Optional.of(state));
        when(store.save(any(SaveState.class))).thenAnswer(inv -> {
            state = inv.getArgument(0);
            return state;
        });
        ApplicationCoordinator coordinator = mock(ApplicationCoordinator.class);
        when(coordinator.withTurnLock(any())).thenAnswer(inv -> ((Callable<?>) inv.getArgument(0)).call());
        when(coordinator.inTransaction(any())).thenAnswer(inv -> ((Supplier<?>) inv.getArgument(0)).get());
        org.mockito.Mockito.doAnswer(inv -> {
            ((Runnable) inv.getArgument(0)).run();
            return null;
        }).when(coordinator).runWithTurnLock(any(Runnable.class));
        service = new GameSessionService(store, coordinator);
    }

    private static CombatState combat(int roundNo) {
        return new CombatState("enc_1", roundNo, List.of("c_hero", "c_enemy"), 0,
                List.of(
                        new CombatantState("c_hero", "沈砚", "ally", 10, 10, List.of()),
                        new CombatantState("c_enemy", "敌人", "enemy", 8, 8, List.of())),
                5);
    }

    private static ChatState chat(int messageNo) {
        return new ChatState("chat_1", "c_ally", "阿岚", 4, messageNo,
                List.of(new ChatMessage(messageNo, ChatRole.PLAYER, "c_hero", "沈砚", "你好")),
                "", List.of());
    }

    @Test
    void combatSessionStartsAndUpdatesWithRoundFence() {
        GameSessionState session = service.startCombat(combat(1));
        assertEquals(GameMode.COMBAT, session.mode());
        assertEquals("enc_1", session.activeLoopId());
        assertEquals(1L, session.modeEpoch());
        assertEquals(4, SaveStateData.of(state).turnNo(), "进入战斗不应推进外层 turnNo");
        assertEquals(1, SaveStateData.of(state).combatState().roundNo());
        assertNull(SaveStateData.of(state).chatState());

        CombatState next = combat(2);
        assertEquals(next, service.updateCombatState(next, 1));
        assertEquals(2, SaveStateData.of(state).combatState().roundNo());

        assertThrows(IllegalStateException.class, () -> service.updateCombatState(combat(2), 1),
                "旧 round 过期提交应被拒绝");
        GameSessionState world = GameSessionState.story();
        SaveStateData.of(state).gameSession(world);
        assertThrows(IllegalStateException.class, () -> service.updateCombatState(combat(3), 2));
    }

    @Test
    void chatSessionStartsAndUpdatesWithMessageFence() {
        GameSessionState session = service.startChat(chat(1));
        assertEquals(GameMode.CHAT, session.mode());
        assertEquals("chat_1", session.activeLoopId());
        assertEquals(1L, session.modeEpoch());
        assertEquals(4, SaveStateData.of(state).turnNo());
        assertEquals(1, SaveStateData.of(state).chatState().messageNo());
        assertNull(SaveStateData.of(state).combatState());

        ChatState next = chat(2);
        assertEquals(next, service.updateChatState(next, 1));
        assertEquals(2, SaveStateData.of(state).chatState().messageNo());
        assertThrows(IllegalStateException.class, () -> service.updateChatState(chat(2), 1));
        assertThrows(IllegalStateException.class, () -> service.updateCombatState(combat(1), 1));
    }

    @Test
    void modeTransitionsRejectNestedOrInvalidStarts() {
        service.startCombat(combat(1));
        assertThrows(IllegalStateException.class, () -> service.startCombat(combat(1)),
                "COMBAT 中不能直接再进入战遇");
        assertThrows(IllegalStateException.class, () -> service.startChat(chat(1)),
                "COMBAT 中不能直接进入聊天");
    }
}
