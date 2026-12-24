package com.wanxiang.engine.service.read;

import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.store.SaveStateStore;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DefaultSaveStateReaderTest {

    @Test
    @SuppressWarnings("unchecked")
    void returnsDetachedSaveStateViewWithDeepCopiedData() {
        SaveStateStore repo = mock(SaveStateStore.class);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("turnNo", 4);
        data.put("nodeOrd", 2);
        data.put("activeArc", "a_main");
        data.put("facts", new ArrayList<>(List.of("fact-1")));
        Instant updatedAt = Instant.parse("2026-12-24T01:02:03Z");
        SaveState st = SaveState.builder().slot("slot1").day(2).hour(9).minute(30)
                .locationId("r_home").playerId("c_hero").chapter("ch1")
                .data(data).updatedAt(updatedAt).build();
        when(repo.find("slot1")).thenReturn(Optional.of(st));

        DefaultSaveStateReader reader = new DefaultSaveStateReader(repo);
        SaveStateView view = reader.current().orElseThrow();
        assertEquals("slot1", view.slot());
        assertEquals(2, view.day());
        assertEquals(9, view.hour());
        assertEquals(30, view.minute());
        assertEquals("r_home", view.locationId());
        assertEquals("c_hero", view.playerId());
        assertEquals("ch1", view.chapter());
        assertEquals(updatedAt, view.updatedAt());
        assertEquals(4, view.turnNo());
        assertEquals(2, view.nodeOrd());
        assertEquals("a_main", view.activeArc());
        assertNull(view.ending());
        assertEquals(List.of("fact-1"), view.data().facts());

        // 原始状态或嵌套列表后续修改不影响已生成视图；视图写入也不回写原存档
        ((List<String>) st.getData().get("facts")).add("fact-2");
        data.put("turnNo", 99);
        assertEquals(List.of("fact-1"), view.data().facts());
        assertEquals(4, view.turnNo());

        view.data().facts().add("view-only");
        assertEquals(List.of("fact-1", "fact-2"), st.getData().get("facts"));

        assertTrue(reader.load("missing").isEmpty());
        assertTrue(reader.load(" ").isEmpty());
    }
}
