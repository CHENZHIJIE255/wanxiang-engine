package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.state.SaveState;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TurnWorkingStateTest {

    private final ObjectMapper om = new ObjectMapper();

    @Test
    @SuppressWarnings("unchecked")
    void promptCopyDeepCopiesNestedDataAndDoesNotMutateBaseline() {
        Map<String, Object> flags = new LinkedHashMap<>();
        flags.put("original", true);
        Map<String, Object> nested = new LinkedHashMap<>();
        nested.put("list", new ArrayList<>(List.of("a")));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("turnNo", 2);
        data.put("flags", flags);
        data.put("nested", nested);
        SaveState baseline = SaveState.builder().slot("slot1").day(3).hour(4).minute(5)
                .locationId("r_home").playerId("c_hero").chapter("ch1").data(data).build();

        TurnWorkingState working = TurnWorkingState.promptCopyOf(baseline, om);
        working.state().setDay(9);
        working.data().flags().put("working_only", true);
        ((List<Object>) ((Map<String, Object>) working.state().getData().get("nested")).get("list")).add("b");

        assertEquals(3, baseline.getDay());
        assertFalse(((Map<String, Object>) baseline.getData().get("flags")).containsKey("working_only"));
        assertEquals(List.of("a"), ((Map<String, Object>) baseline.getData().get("nested")).get("list"));
        assertEquals(2, working.data().turnNo());
        assertEquals("slot1", working.state().getSlot());
    }

    @Test
    void handlesMissingDataMap() {
        SaveState baseline = SaveState.builder().slot("slot1").build();
        TurnWorkingState working = TurnWorkingState.promptCopyOf(baseline, om);
        assertNotNull(working.state().getData());
        assertNotNull(working.data());
        working.data().turnNo(1);
        assertFalse(baseline.getData().containsKey("turnNo"), "工作副本写入不应污染基线 Map");
        assertEquals(1, working.data().turnNo());
    }
}
