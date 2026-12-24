package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.entity.Memory;
import com.wanxiang.engine.repo.MemoryRepo;
import com.wanxiang.engine.service.store.MemoryStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/** MemoryStore 的 JPA 适配器。 */
@Component
@RequiredArgsConstructor
public class JpaMemoryStore implements MemoryStore {

    private final MemoryRepo memoryRepo;

    @Override
    public Memory save(Memory memory) {
        return memoryRepo.save(memory);
    }

    @Override
    public List<Memory> saveAll(List<Memory> memories) {
        return memoryRepo.saveAll(memories);
    }

    @Override
    public List<Memory> findAll() {
        return memoryRepo.findAll();
    }

    @Override
    public List<Memory> findByActorIdOrderBySalienceDesc(String actorId) {
        if (actorId == null || actorId.isBlank()) return List.of();
        return memoryRepo.findByActorIdOrderBySalienceDesc(actorId);
    }

    @Override
    public void delete(Memory memory) {
        memoryRepo.delete(memory);
    }

    @Override
    public void deleteAll() {
        memoryRepo.deleteAll();
    }
}
