package com.wanxiang.engine.service.turn;

import java.nio.file.Path;
import java.util.Map;

/**
 * 快照存储端口：把快照目录/文件格式与 TurnSnapshotService 的流程编排解耦。
 * write 负责运行时表 JSON 与 meta.json；readSchemaVersion/read 负责版本校验与读取。
 */
interface SnapshotStore {

    void write(Path dir, SnapshotTableData data, Map<String, Object> meta) throws Exception;

    int readSchemaVersion(Path dir);

    SnapshotTableData read(Path dir, int schemaVersion) throws Exception;
}
