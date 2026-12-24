package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class TurnSnapshotSchemaTest {

    private final ObjectMapper om = new ObjectMapper().findAndRegisterModules();
    private final FileSnapshotStore store = new FileSnapshotStore(om,
            new TurnSnapshotCodec(om, new com.wanxiang.engine.service.store.LocalFileStore()),
            new com.wanxiang.engine.service.store.LocalFileStore());

    @Test
    void requiresCurrentSnapshotSchemaVersion(@TempDir Path dir) throws Exception {
        assertThrows(IllegalArgumentException.class, () -> store.readSchemaVersion(dir),
                "缺少 meta.json 的快照应被拒绝");

        Files.writeString(dir.resolve("meta.json"), "{\"turnNo\":1}");
        assertThrows(IllegalArgumentException.class, () -> store.readSchemaVersion(dir),
                "缺失 schemaVersion 的旧快照应被拒绝");

        Files.writeString(dir.resolve("meta.json"), "{\"schemaVersion\":2,\"turnNo\":1}");
        assertThrows(IllegalArgumentException.class, () -> store.readSchemaVersion(dir),
                "旧版本快照应被拒绝");

        Files.writeString(dir.resolve("meta.json"), "{\"schemaVersion\":3,\"turnNo\":1}");
        assertEquals(SnapshotStore.SCHEMA_VERSION, store.readSchemaVersion(dir));

        Files.writeString(dir.resolve("meta.json"), "{\"schemaVersion\":999}");
        assertThrows(IllegalArgumentException.class, () -> store.readSchemaVersion(dir),
                "未来版本快照应被显式拒绝");
    }
}
