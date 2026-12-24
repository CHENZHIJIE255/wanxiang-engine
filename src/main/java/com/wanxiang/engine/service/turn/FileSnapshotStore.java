package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.service.store.FileStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.util.Map;

/** SnapshotStore 的文件系统实现：当前 TurnSnapshotCodec 文件格式与 meta.json 版本校验。 */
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
        Path meta = dir.resolve("meta.json");
        if (!fileStore.isRegularFile(meta)) {
            throw new IllegalArgumentException("Snapshot is missing meta.json: " + dir);
        }
        try {
            JsonNode node = om.readTree(fileStore.readString(meta));
            int version = node != null && node.hasNonNull("schemaVersion")
                    ? node.path("schemaVersion").asInt(-1) : -1;
            if (version != SnapshotStore.SCHEMA_VERSION) {
                throw new IllegalArgumentException("Unsupported snapshot schemaVersion " + version
                        + " (expected " + SnapshotStore.SCHEMA_VERSION + ")");
            }
            return version;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid snapshot meta.json: " + e.getMessage(), e);
        }
    }

    @Override
    public SnapshotTableData read(Path dir) throws Exception {
        return snapshotCodec.read(dir);
    }

    private void writeJson(Path file, Object value) throws Exception {
        fileStore.writeString(file, om.writerWithDefaultPrettyPrinter().writeValueAsString(value));
    }
}
