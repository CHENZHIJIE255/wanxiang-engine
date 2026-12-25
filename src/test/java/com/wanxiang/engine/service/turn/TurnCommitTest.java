package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.state.GameMode;
import com.wanxiang.engine.domain.state.GameSessionState;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.state.SaveStateSchema;
import com.wanxiang.engine.service.store.SaveStateStore;
import org.junit.jupiter.api.Test;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TurnCommitTest {

    private final ObjectMapper om = new ObjectMapper();

    private TurnDraft draft() {
        return new TurnDraft("ctx", List.of(), om.createArrayNode(), "narration",
                om.createArrayNode(), om.createObjectNode(), List.of(), List.of(), List.of(), List.of());
    }

    @Test
    void commitGuardRejectsModeEpochLoopAndStaleTurnBeforeMutation() {
        SaveStateStore store = mock(SaveStateStore.class);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put(SaveStateSchema.VERSION_KEY, SaveStateSchema.CURRENT_VERSION);
        data.put("turnNo", 2);
        SaveState st = SaveState.builder().slot("slot1").day(1).hour(8).minute(0)
                .locationId("r_home").playerId("c_hero").data(data).build();
        GameSessionState combat = GameSessionState.story().enterCombat("enc_1");
        SaveStateData.of(st).gameSession(combat);
        when(store.find(TurnPipeline.SLOT)).thenReturn(Optional.of(st));

        TurnApplyService service = new TurnApplyService(store, null, null, null, null, null,
                null, null, null, null, om);

        IllegalStateException modeError = assertThrows(IllegalStateException.class,
                () -> service.apply(new TurnCommit(GameMode.STORY, combat.modeEpoch(), null, 2, "act", draft())));
        assertTrue(modeError.getMessage().contains("Game mode mismatch"));
        assertNotNull(st.getData().get("gameMode"), "被拒绝的提交不得修改状态");
        assertEquals(2, SaveStateData.of(st).turnNo());

        IllegalStateException epochError = assertThrows(IllegalStateException.class,
                () -> service.apply(new TurnCommit(GameMode.COMBAT, combat.modeEpoch() - 1, "enc_1", 2, "act", draft())));
        assertTrue(epochError.getMessage().contains("expectedModeEpoch"));

        IllegalStateException loopError = assertThrows(IllegalStateException.class,
                () -> service.apply(new TurnCommit(GameMode.COMBAT, combat.modeEpoch(), "enc_other", 2, "act", draft())));
        assertTrue(loopError.getMessage().contains("activeLoopId"));

        IllegalStateException staleError = assertThrows(IllegalStateException.class,
                () -> service.apply(new TurnCommit(GameMode.COMBAT, combat.modeEpoch(), "enc_1", 1, "act", draft())));
        assertTrue(staleError.getMessage().contains("Stale turn commit"));
        assertEquals(2, SaveStateData.of(st).turnNo(), "过期提交不得推进回合");
    }
}
