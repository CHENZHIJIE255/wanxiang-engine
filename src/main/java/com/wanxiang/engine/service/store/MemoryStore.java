package com.wanxiang.engine.service.store;

import com.wanxiang.engine.domain.event.Memory;

import java.util.List;
import java.util.Optional;

/** 角色记忆写路径端口。 */
public interface MemoryStore {

    Memory save(Memory memory);

    List<Memory> saveAll(List<Memory> memories);

    List<Memory> findAll();

    Optional<Memory> findById(String id);

    List<Memory> findByActorIdOrderBySalienceDesc(String actorId);

    List<Memory> findByActorIdAndSubjectIdsContainingOrderBySalienceDesc(String actorId, String subjectToken);

    boolean existsById(String id);

    long count();

    void delete(Memory memory);

    void deleteById(String id);

    void deleteAll();
}
