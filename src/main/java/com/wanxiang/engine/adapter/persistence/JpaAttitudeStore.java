package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.domain.actor.Attitude;
import com.wanxiang.engine.repo.AttitudeRepo;
import com.wanxiang.engine.service.store.AttitudeStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/** AttitudeStore 的 JPA 适配器：领域 Attitude 与实体通过 AttitudeMapper 隔离。 */
@Component
@RequiredArgsConstructor
public class JpaAttitudeStore implements AttitudeStore {

    private final AttitudeRepo attitudeRepo;
    private final AttitudeMapper mapper;

    @Override
    public List<Attitude> findAll() {
        return attitudeRepo.findAll().stream().map(mapper::toDomain).toList();
    }

    @Override
    public long count() {
        return attitudeRepo.count();
    }

    @Override
    public List<Attitude> findByObserverIdAndTargetId(String observerId, String targetId) {
        if (observerId == null || observerId.isBlank() || targetId == null || targetId.isBlank()) return List.of();
        return attitudeRepo.findByObserverIdAndTargetId(observerId, targetId).stream().map(mapper::toDomain).toList();
    }

    @Override
    public Attitude save(Attitude attitude) {
        return mapper.toDomain(attitudeRepo.save(mapper.toEntity(attitude)));
    }

    @Override
    public List<Attitude> saveAll(List<Attitude> attitudes) {
        return attitudeRepo.saveAll(attitudes.stream().map(mapper::toEntity).toList())
                .stream().map(mapper::toDomain).toList();
    }

    @Override
    public void delete(Attitude attitude) {
        if (attitude == null || attitude.getId() == null) return;
        attitudeRepo.findById(attitude.getId()).ifPresent(attitudeRepo::delete);
    }

    @Override
    public void deleteAll() {
        attitudeRepo.deleteAll();
    }
}
