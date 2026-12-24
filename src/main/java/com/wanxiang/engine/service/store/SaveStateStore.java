package com.wanxiang.engine.service.store;

import com.wanxiang.engine.domain.state.SaveState;

import java.util.List;
import java.util.Optional;

/** 存档状态写路径端口：读出的 SaveState 是独立领域副本，修改后必须显式 save；JPA 版本冲突由适配器检查。 */
public interface SaveStateStore {

    Optional<SaveState> find(String slot);

    List<SaveState> findAll();

    SaveState save(SaveState state);

    List<SaveState> saveAll(List<SaveState> states);

    boolean exists(String slot);

    void deleteAll();
}
