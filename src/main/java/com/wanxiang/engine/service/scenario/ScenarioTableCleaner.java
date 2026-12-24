package com.wanxiang.engine.service.scenario;

import com.wanxiang.engine.service.store.ScenarioCleanupStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 完整导入/重载剧本前清空全部剧本与运行时数据表。 */
@Service
@RequiredArgsConstructor
class ScenarioTableCleaner {

    private final ScenarioCleanupStore cleanupStore;

    void deleteAllTables() {
        cleanupStore.deleteAllScenarioAndRuntimeData();
    }
}
