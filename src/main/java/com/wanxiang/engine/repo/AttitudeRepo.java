package com.wanxiang.engine.repo;

import com.wanxiang.engine.entity.Attitude;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AttitudeRepo extends JpaRepository<Attitude, String> {
    List<Attitude> findByObserverIdAndTargetId(String observerId, String targetId);
}
