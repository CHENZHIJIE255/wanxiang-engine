package com.wanxiang.engine.service.store;

import com.wanxiang.engine.domain.state.SaveState;

import java.util.List;
import java.util.Optional;

/** 存档状态写路径端口：回合落库、快照/回滚等通过该端口访问持久化存档。 */
public interface SaveStateStore {

    Optional<SaveState> find(String slot);

    List<SaveState> findAll();

    SaveState save(SaveState state);

    List<SaveState> saveAll(List<SaveState> states);

    boolean exists(String slot);

    void deleteAll();
}
