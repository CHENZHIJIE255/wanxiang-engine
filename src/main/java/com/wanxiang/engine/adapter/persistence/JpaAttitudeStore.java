package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.entity.Attitude;
import com.wanxiang.engine.repo.AttitudeRepo;
import com.wanxiang.engine.service.store.AttitudeStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/** AttitudeStore 的 JPA 适配器。 */
@Component
@RequiredArgsConstructor
public class JpaAttitudeStore implements AttitudeStore {

    private final AttitudeRepo attitudeRepo;

    @Override
    public List<Attitude> findAll() {
        return attitudeRepo.findAll();
    }

    @Override
    public List<Attitude> saveAll(List<Attitude> attitudes) {
        return attitudeRepo.saveAll(attitudes);
    }

    @Override
    public void delete(Attitude attitude) {
        attitudeRepo.delete(attitude);
    }

    @Override
    public void deleteAll() {
        attitudeRepo.deleteAll();
    }
}
