package com.wanxiang.engine.repo;

import com.wanxiang.engine.adapter.persistence.entity.BeliefEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BeliefRepo extends JpaRepository<BeliefEntity, String> {
    List<BeliefEntity> findByHolderId(String holderId);
}
