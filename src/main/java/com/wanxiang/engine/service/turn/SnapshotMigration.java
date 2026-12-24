package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.event.Memory;
import com.wanxiang.engine.service.store.FileStore;

import java.nio.file.Path;
import java.util.List;

/** 存档/回滚快照格式版本校验与逐版本迁移。 */
final class SnapshotMigration {

    static final int CURRENT_VERSION = 3;

    private SnapshotMigration() {}

    static int validateDirectory(ObjectMapper om, FileStore fileStore, Path dir) {
        Path meta = dir.resolve("meta.json");
        if (!fileStore.exists(meta)) return 1;
        try {
            JsonNode node = om.readTree(fileStore.readString(meta));
            int version = node == null || !node.hasNonNull("schemaVersion")
                    ? 1 : node.path("schemaVersion").asInt(1);
            if (version > CURRENT_VERSION) {
                throw new IllegalArgumentException("Unsupported snapshot schemaVersion " + version
                        + " (max supported: " + CURRENT_VERSION + ")");
            }
            return Math.max(1, version);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            // meta.json 损坏时沿用旧版行为按 v1 兼容
            return 1;
        }
    }

    /** 按快照原始版本执行逐版本迁移；v1 → v2 补齐 Memory 检索字段默认值，v3 起由 TurnSnapshotCodec 的 DTO 契约负责。 */
    static void migrate(int fromVersion, List<Memory> memories) {
        int version = Math.max(1, fromVersion);
        if (version < 2) migrateV1ToV2(memories);
    }

    private static void migrateV1ToV2(List<Memory> memories) {
        if (memories == null) return;
        for (Memory m : memories) normalizeMemoryDefaults(m);
    }

    static void normalizeMemoryDefaults(Memory m) {
        if (m == null) return;
        if (m.getSubjectIds() == null) m.setSubjectIds("");
        if (m.getKind() == null || m.getKind().isBlank()) m.setKind("event");
        if (m.getKeywords() == null) m.setKeywords("");
    }
}
