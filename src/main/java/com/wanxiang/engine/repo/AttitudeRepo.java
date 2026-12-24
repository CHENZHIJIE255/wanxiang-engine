package com.wanxiang.engine.repo;

import com.wanxiang.engine.adapter.persistence.entity.AttitudeEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AttitudeRepo extends JpaRepository<AttitudeEntity, String> {
    List<AttitudeEntity> findByObserverIdAndTargetId(String observerId, String targetId);
}
