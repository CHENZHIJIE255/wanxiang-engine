package com.wanxiang.engine.repo;

import com.wanxiang.engine.adapter.persistence.entity.ArcNodeEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ArcNodeRepo extends JpaRepository<ArcNodeEntity, String> {
    List<ArcNodeEntity> findByArcIdOrderByOrdAsc(String arcId);
}
