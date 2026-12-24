package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.entity.Belief;
import com.wanxiang.engine.repo.BeliefRepo;
import com.wanxiang.engine.service.store.BeliefStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/** BeliefStore 的 JPA 适配器。 */
@Component
@RequiredArgsConstructor
public class JpaBeliefStore implements BeliefStore {

    private final BeliefRepo beliefRepo;

    @Override
    public Belief save(Belief belief) {
        return beliefRepo.save(belief);
    }

    @Override
    public List<Belief> saveAll(List<Belief> beliefs) {
        return beliefRepo.saveAll(beliefs);
    }

    @Override
    public List<Belief> findAll() {
        return beliefRepo.findAll();
    }

    @Override
    public List<Belief> findByHolderId(String holderId) {
        if (holderId == null || holderId.isBlank()) return List.of();
        return beliefRepo.findByHolderId(holderId);
    }

    @Override
    public void delete(Belief belief) {
        beliefRepo.delete(belief);
    }

    @Override
    public void deleteAll() {
        beliefRepo.deleteAll();
    }
}
