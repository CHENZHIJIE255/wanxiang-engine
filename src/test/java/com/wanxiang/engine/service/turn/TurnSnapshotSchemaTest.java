package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.event.Memory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class TurnSnapshotSchemaTest {

    private final ObjectMapper om = new ObjectMapper();

    @Test
    void validatesSnapshotSchemaVersionAndNormalizesLegacyMemories(@TempDir Path dir) throws Exception {
        SnapshotStore store = new FileSnapshotStore(om, new TurnSnapshotCodec(om, new com.wanxiang.engine.service.store.LocalFileStore()), new com.wanxiang.engine.service.store.LocalFileStore());
        TurnSnapshotService svc = new TurnSnapshotService(store,
                null, null, null, null, null, null, null, null, null, null, null, null, null);
        Files.writeString(dir.resolve("meta.json"), "{\"schemaVersion\":999}");
        assertThrows(IllegalArgumentException.class, () -> svc.validateSnapshotSchemaVersion(dir),
                "未来版本快照应被显式拒绝");

        Files.writeString(dir.resolve("meta.json"), "{\"turnNo\":1}");
        assertDoesNotThrow(() -> svc.validateSnapshotSchemaVersion(dir), "旧快照缺失 schemaVersion 应按 v1 兼容");

        Files.writeString(dir.resolve("meta.json"), "{\"schemaVersion\":2,\"turnNo\":1}");
        assertDoesNotThrow(() -> svc.validateSnapshotSchemaVersion(dir));

        Files.writeString(dir.resolve("meta.json"), "{\"schemaVersion\":3,\"turnNo\":1}");
        assertDoesNotThrow(() -> svc.validateSnapshotSchemaVersion(dir));

        Memory legacy = Memory.builder().id("m_1").note("legacy").subjectIds(null).kind(null).keywords(null).build();
        SnapshotMigration.migrate(1, java.util.List.of(legacy));
        assertEquals("", legacy.getSubjectIds());
        assertEquals("event", legacy.getKind());
        assertEquals("", legacy.getKeywords());
        assertEquals(3, SnapshotMigration.CURRENT_VERSION);
    }
}
