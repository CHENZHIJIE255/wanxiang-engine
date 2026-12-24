package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.domain.actor.Belief;
import com.wanxiang.engine.repo.BeliefRepo;
import com.wanxiang.engine.service.store.BeliefStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/** BeliefStore 的 JPA 适配器：领域 Belief 与实体通过 BeliefMapper 隔离。 */
@Component
@RequiredArgsConstructor
public class JpaBeliefStore implements BeliefStore {

    private final BeliefRepo beliefRepo;
    private final BeliefMapper mapper;

    @Override
    public Belief save(Belief belief) {
        return mapper.toDomain(beliefRepo.save(mapper.toEntity(belief)));
    }

    @Override
    public List<Belief> saveAll(List<Belief> beliefs) {
        return beliefRepo.saveAll(beliefs.stream().map(mapper::toEntity).toList())
                .stream().map(mapper::toDomain).toList();
    }

    @Override
    public List<Belief> findAll() {
        return beliefRepo.findAll().stream().map(mapper::toDomain).toList();
    }

    @Override
    public List<Belief> findByHolderId(String holderId) {
        if (holderId == null || holderId.isBlank()) return List.of();
        return beliefRepo.findByHolderId(holderId).stream().map(mapper::toDomain).toList();
    }

    @Override
    public void delete(Belief belief) {
        if (belief == null || belief.getId() == null) return;
        beliefRepo.findById(belief.getId()).ifPresent(beliefRepo::delete);
    }

    @Override
    public void deleteAll() {
        beliefRepo.deleteAll();
    }
}
