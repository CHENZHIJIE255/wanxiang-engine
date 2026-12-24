package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.service.store.FileStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.util.Map;

/** SnapshotStore 的文件系统实现：沿用现有 TurnSnapshotCodec 文件格式与 meta.json 版本校验。 */
@Component
@RequiredArgsConstructor
class FileSnapshotStore implements SnapshotStore {

    private final ObjectMapper om;
    private final TurnSnapshotCodec snapshotCodec;
    private final FileStore fileStore;

    @Override
    public void write(Path dir, SnapshotTableData data, Map<String, Object> meta) throws Exception {
        snapshotCodec.write(dir, data);
        if (meta != null) writeJson(dir.resolve("meta.json"), meta);
    }

    @Override
    public int readSchemaVersion(Path dir) {
        return SnapshotMigration.validateDirectory(om, fileStore, dir);
    }

    @Override
    public SnapshotTableData read(Path dir, int schemaVersion) throws Exception {
        return snapshotCodec.read(dir, schemaVersion);
    }

    private void writeJson(Path file, Object value) throws Exception {
        fileStore.writeString(file, om.writerWithDefaultPrettyPrinter().writeValueAsString(value));
    }
}
