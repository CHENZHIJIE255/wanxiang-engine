package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.SaveStateEntity;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.repo.SaveRepo;
import com.wanxiang.engine.service.store.SaveStateStore;
import lombok.RequiredArgsConstructor;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** SaveStateStore 的 JPA 适配器：领域 SaveState 与 SaveStateEntity 通过 SaveStateMapper 隔离。 */
@Component
@RequiredArgsConstructor
public class JpaSaveStateStore implements SaveStateStore {

    private final SaveRepo saveRepo;
    private final SaveStateMapper mapper;

    @Override
    public Optional<SaveState> find(String slot) {
        if (slot == null || slot.isBlank()) return Optional.empty();
        return saveRepo.findById(slot).map(mapper::toDomain);
    }

    @Override
    public List<SaveState> findAll() {
        return saveRepo.findAll().stream().map(mapper::toDomain).toList();
    }

    @Override
    public SaveState save(SaveState state) {
        if (state == null) throw new IllegalArgumentException("SaveState is required");
        SaveStateEntity existing = state.getSlot() == null ? null : saveRepo.findById(state.getSlot()).orElse(null);
        SaveStateEntity saved;
        if (existing != null) {
            if (state.getVersion() != null && !Objects.equals(state.getVersion(), existing.getVersion())) {
                throw new ObjectOptimisticLockingFailureException(SaveStateEntity.class, state.getSlot());
            }
            mapper.copyInto(state, existing);
            saved = saveRepo.save(existing);
        } else {
            SaveStateEntity entity = mapper.toEntity(state);
            entity.setVersion(null);
            saved = saveRepo.save(entity);
        }
        state.setVersion(saved.getVersion());
        return mapper.toDomain(saved);
    }

    @Override
    public List<SaveState> saveAll(List<SaveState> states) {
        List<SaveState> out = new ArrayList<>();
        if (states == null) return out;
        for (SaveState state : states) out.add(save(state));
        return out;
    }

    @Override
    public boolean exists(String slot) {
        return slot != null && !slot.isBlank() && saveRepo.existsById(slot);
    }

    @Override
    public void deleteAll() {
        saveRepo.deleteAll();
    }
}
