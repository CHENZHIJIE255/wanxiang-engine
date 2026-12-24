package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.domain.event.Memory;
import com.wanxiang.engine.repo.MemoryRepo;
import com.wanxiang.engine.service.store.MemoryStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/** MemoryStore 的 JPA 适配器：领域 Memory 与 MemoryEntity 通过 MemoryMapper 隔离。 */
@Component
@RequiredArgsConstructor
public class JpaMemoryStore implements MemoryStore {

    private final MemoryRepo memoryRepo;
    private final MemoryMapper mapper;

    @Override
    public Memory save(Memory memory) {
        return mapper.toDomain(memoryRepo.save(mapper.toEntity(memory)));
    }

    @Override
    public List<Memory> saveAll(List<Memory> memories) {
        return memoryRepo.saveAll(memories.stream().map(mapper::toEntity).toList())
                .stream().map(mapper::toDomain).toList();
    }

    @Override
    public List<Memory> findAll() {
        return memoryRepo.findAll().stream().map(mapper::toDomain).toList();
    }

    @Override
    public Optional<Memory> findById(String id) {
        if (id == null || id.isBlank()) return Optional.empty();
        return memoryRepo.findById(id).map(mapper::toDomain);
    }

    @Override
    public List<Memory> findByActorIdOrderBySalienceDesc(String actorId) {
        if (actorId == null || actorId.isBlank()) return List.of();
        return memoryRepo.findByActorIdOrderBySalienceDesc(actorId).stream().map(mapper::toDomain).toList();
    }

    @Override
    public List<Memory> findByActorIdAndSubjectIdsContainingOrderBySalienceDesc(String actorId, String subjectToken) {
        if (actorId == null || actorId.isBlank()) return List.of();
        return memoryRepo.findByActorIdAndSubjectIdsContainingOrderBySalienceDesc(actorId, subjectToken)
                .stream().map(mapper::toDomain).toList();
    }

    @Override
    public boolean existsById(String id) {
        return id != null && !id.isBlank() && memoryRepo.existsById(id);
    }

    @Override
    public long count() {
        return memoryRepo.count();
    }

    @Override
    public void delete(Memory memory) {
        if (memory == null || memory.getId() == null) return;
        memoryRepo.findById(memory.getId()).ifPresent(memoryRepo::delete);
    }

    @Override
    public void deleteById(String id) {
        if (id != null && !id.isBlank()) memoryRepo.deleteById(id);
    }

    @Override
    public void deleteAll() {
        memoryRepo.deleteAll();
    }
}
