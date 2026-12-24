package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.state.SaveState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class FileSnapshotStoreTest {

    private final ObjectMapper om = new ObjectMapper().findAndRegisterModules();
    private final FileSnapshotStore store = new FileSnapshotStore(om, new TurnSnapshotCodec(om, new com.wanxiang.engine.service.store.LocalFileStore()), new com.wanxiang.engine.service.store.LocalFileStore());

    @Test
    void writesMetaAndTablesThroughStoreAndValidatesSchemaVersion(@TempDir Path dir) throws Exception {
        SaveState state = SaveState.builder().slot("slot1").day(1).hour(8).minute(0)
                .locationId("r_home").playerId("c_hero").chapter("ch1")
                .data(new LinkedHashMap<>(Map.of("turnNo", 2, "stateVersion", 1))).build();
        SnapshotTableData data = new SnapshotTableData(List.of(state), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(), List.of());
        store.write(dir, data, Map.of("schemaVersion", 3, "turnNo", 2));

        assertTrue(Files.isRegularFile(dir.resolve("save_state.json")));
        assertTrue(Files.isRegularFile(dir.resolve("meta.json")));
        assertEquals(3, store.readSchemaVersion(dir));
        SnapshotTableData read = store.read(dir);
        assertEquals(1, read.saveStates().size());
        assertEquals("slot1", read.saveStates().get(0).getSlot());
        assertEquals(2, ((Number) read.saveStates().get(0).getData().get("turnNo")).intValue());

        Files.writeString(dir.resolve("meta.json"), "{\"schemaVersion\":999}");
        assertThrows(IllegalArgumentException.class, () -> store.readSchemaVersion(dir));
    }
}
