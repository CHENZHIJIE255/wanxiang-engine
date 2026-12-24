package com.wanxiang.engine.service.store;

/** 剧本切换/完整重载时的整库清理端口。 */
public interface ScenarioCleanupStore {

    void deleteAllScenarioAndRuntimeData();
}
