package com.wanxiang.engine.service.store;

import com.wanxiang.engine.entity.SaveState;

import java.util.Optional;

/** 存档状态写路径端口：回合落库、快照/回滚等通过该端口访问持久化存档。 */
public interface SaveStateStore {

    Optional<SaveState> find(String slot);

    SaveState save(SaveState state);

    boolean exists(String slot);
}
