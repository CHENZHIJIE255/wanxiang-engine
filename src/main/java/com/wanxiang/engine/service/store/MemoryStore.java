package com.wanxiang.engine.service.store;

import com.wanxiang.engine.entity.Memory;

import java.util.List;

/** 角色记忆写路径端口。 */
public interface MemoryStore {

    Memory save(Memory memory);

    List<Memory> saveAll(List<Memory> memories);

    List<Memory> findAll();

    List<Memory> findByActorIdOrderBySalienceDesc(String actorId);

    void delete(Memory memory);

    void deleteAll();
}
