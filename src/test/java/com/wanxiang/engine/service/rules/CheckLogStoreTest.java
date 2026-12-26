package com.wanxiang.engine.service.rules;

import com.wanxiang.engine.domain.rules.CheckResult;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.state.SaveStateData;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CheckLogStoreTest {

    private CheckResult result(int dc) {
        return new CheckResult("c_hero", "stealth", "潜行", "1d20",
                List.of(12), 2, 14, dc, 14 >= dc, 14 - dc);
    }

    @Test
    void appendsTrimsAndRoundTripsCheckLog() {
        SaveState st = SaveState.builder().slot("slot1").data(new LinkedHashMap<>()).build();
        CheckLogStore store = new CheckLogStore();
        store.append(st, result(10));
        assertEquals(1, store.recent(st).size());
        assertEquals("c_hero", store.recent(st).get(0).actorId());
        assertEquals(List.of(12), store.recent(st).get(0).rolls());

        for (int i = 0; i < CheckLogStore.MAX_ENTRIES + 5; i++) {
            store.append(st, result(10 + i));
        }
        assertEquals(CheckLogStore.MAX_ENTRIES, store.recent(st).size());
        assertEquals(10 + CheckLogStore.MAX_ENTRIES + 4, store.recent(st).get(CheckLogStore.MAX_ENTRIES - 1).dc());

        store.clear(st);
        assertTrue(store.recent(st).isEmpty());
    }

    @Test
    void skipsCorruptedEntriesAndResetsWithRuntimeState() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("checkLog", new ArrayList<>(List.of(
                Map.of("actorId", "c_hero", "attribute", "stealth", "rolls", List.of(10), "total", 10, "dc", 10, "success", true),
                "broken-entry")));
        SaveState st = SaveState.builder().slot("slot1").data(data).build();
        SaveStateData stateData = SaveStateData.of(st);
        assertEquals(1, stateData.checkLog().size());
        assertEquals("c_hero", stateData.checkLog().get(0).actorId());

        stateData.clearRuntimeStateForReset();
        assertFalse(st.getData().containsKey("checkLog"));
    }
}
