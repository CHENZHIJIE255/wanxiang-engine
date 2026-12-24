package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.entity.SaveState;
import com.wanxiang.engine.repo.SaveRepo;
import com.wanxiang.engine.service.store.SaveStateStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/** SaveStateStore 的 JPA 适配器。 */
@Component
@RequiredArgsConstructor
public class JpaSaveStateStore implements SaveStateStore {

    private final SaveRepo saveRepo;

    @Override
    public Optional<SaveState> find(String slot) {
        if (slot == null || slot.isBlank()) return Optional.empty();
        return saveRepo.findById(slot);
    }

    @Override
    public List<SaveState> findAll() {
        return saveRepo.findAll();
    }

    @Override
    public SaveState save(SaveState state) {
        return saveRepo.save(state);
    }

    @Override
    public List<SaveState> saveAll(List<SaveState> states) {
        return saveRepo.saveAll(states);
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
