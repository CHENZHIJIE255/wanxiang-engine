package com.wanxiang.engine.repo;

import com.wanxiang.engine.adapter.persistence.entity.ArcClueEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ArcClueRepo extends JpaRepository<ArcClueEntity, String> {
    List<ArcClueEntity> findByArcId(String arcId);
}
