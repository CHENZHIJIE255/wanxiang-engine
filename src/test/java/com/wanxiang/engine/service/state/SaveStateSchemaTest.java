package com.wanxiang.engine.service.state;

import com.wanxiang.engine.domain.state.SaveState;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SaveStateSchemaTest {

    @Test
    void acceptsCurrentVersion() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put(SaveStateSchema.VERSION_KEY, SaveStateSchema.CURRENT_VERSION);
        data.put("turnNo", 4);
        data.put("custom", "keep");
        SaveState st = SaveState.builder().slot("slot1").data(data).build();

        assertEquals(SaveStateSchema.CURRENT_VERSION, SaveStateSchema.versionOf(st));
        assertFalse(SaveStateSchema.normalize(st));
        assertEquals(SaveStateSchema.CURRENT_VERSION, st.getData().get(SaveStateSchema.VERSION_KEY));
        assertEquals(SaveStateSchema.CURRENT_VERSION, SaveStateData.of(st).stateVersion());
        assertEquals(4, st.getData().get("turnNo"));
        assertEquals("keep", st.getData().get("custom"));
    }

    @Test
    void rejectsMissingOldMalformedAndFutureVersions() {
        SaveState missing = SaveState.builder().slot("slot1").data(new LinkedHashMap<>(Map.of("turnNo", 1))).build();
        assertThrows(IllegalArgumentException.class, () -> SaveStateSchema.versionOf(missing));
        assertThrows(IllegalArgumentException.class, () -> SaveStateSchema.normalize(missing));

        SaveState old = SaveState.builder().slot("slot1")
                .data(new LinkedHashMap<>(Map.of(SaveStateSchema.VERSION_KEY, 0))).build();
        assertEquals(0, SaveStateSchema.versionOf(old));
        IllegalArgumentException oldErr = assertThrows(IllegalArgumentException.class, () -> SaveStateSchema.normalize(old));
        assertTrue(oldErr.getMessage().contains("Unsupported save state version"));

        SaveState malformed = SaveState.builder().slot("slot1")
                .data(new LinkedHashMap<>(Map.of(SaveStateSchema.VERSION_KEY, "abc"))).build();
        assertThrows(IllegalArgumentException.class, () -> SaveStateSchema.versionOf(malformed));
        assertThrows(IllegalArgumentException.class, () -> SaveStateSchema.normalize(malformed));

        SaveState future = SaveState.builder().slot("slot1")
                .data(new LinkedHashMap<>(Map.of(SaveStateSchema.VERSION_KEY, SaveStateSchema.CURRENT_VERSION + 1))).build();
        assertEquals(SaveStateSchema.CURRENT_VERSION + 1, SaveStateData.of(future).stateVersion());
        IllegalArgumentException futureErr = assertThrows(IllegalArgumentException.class, () -> SaveStateSchema.normalize(future));
        assertTrue(futureErr.getMessage().contains("Unsupported save state version"));
    }
}
