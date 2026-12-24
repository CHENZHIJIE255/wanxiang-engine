package com.wanxiang.engine.service.state;

import com.wanxiang.engine.domain.state.SaveState;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SaveStateSchemaTest {

    @Test
    void migratesLegacyV0DataTypesAndStampsCurrentVersion() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("turnNo", "4");
        data.put("nodeOrd", "2");
        data.put("flags", new ArrayList<>(List.of("bad")));
        data.put("inventory", "bad");
        data.put("activeArc", 123);
        data.put("custom", "keep");
        SaveState st = SaveState.builder().slot("slot1").data(data).build();

        assertEquals(SaveStateSchema.LEGACY_VERSION, SaveStateSchema.versionOf(st));
        assertTrue(SaveStateSchema.normalize(st));
        assertEquals(SaveStateSchema.CURRENT_VERSION, SaveStateSchema.versionOf(st));
        assertEquals(SaveStateSchema.CURRENT_VERSION, st.getData().get(SaveStateSchema.VERSION_KEY));
        assertEquals(4, st.getData().get("turnNo"));
        assertEquals(2, st.getData().get("nodeOrd"));
        assertTrue(st.getData().get("flags") instanceof Map<?, ?>);
        assertTrue(st.getData().get("inventory") instanceof List<?>);
        assertEquals("123", st.getData().get("activeArc"));
        assertEquals("keep", st.getData().get("custom"));
        assertFalse(SaveStateSchema.normalize(st), "已迁移到当前版本后再次 normalize 应为 no-op");
        assertEquals(SaveStateSchema.CURRENT_VERSION, SaveStateData.of(st).stateVersion());
    }

    @Test
    void invalidNumericFieldsFallBackToDefaults() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("turnNo", "not-a-number");
        data.put("nodeOrd", 3L);
        SaveState st = SaveState.builder().slot("slot1").data(data).build();
        assertTrue(SaveStateData.of(st).normalize());
        assertEquals(0, st.getData().get("turnNo"));
        assertEquals(3, st.getData().get("nodeOrd"));
    }

    @Test
    void rejectsMalformedAndFutureVersions() {
        SaveState malformed = SaveState.builder().slot("slot1")
                .data(new LinkedHashMap<>(Map.of(SaveStateSchema.VERSION_KEY, "abc"))).build();
        assertThrows(IllegalArgumentException.class, () -> SaveStateSchema.versionOf(malformed));
        assertThrows(IllegalArgumentException.class, () -> SaveStateSchema.normalize(malformed));

        SaveState future = SaveState.builder().slot("slot1")
                .data(new LinkedHashMap<>(Map.of(SaveStateSchema.VERSION_KEY, SaveStateSchema.CURRENT_VERSION + 1))).build();
        assertEquals(SaveStateSchema.CURRENT_VERSION + 1, SaveStateData.of(future).stateVersion());
        IllegalArgumentException err = assertThrows(IllegalArgumentException.class, () -> SaveStateSchema.normalize(future));
        assertTrue(err.getMessage().contains("Unsupported save state version"));
    }
}
