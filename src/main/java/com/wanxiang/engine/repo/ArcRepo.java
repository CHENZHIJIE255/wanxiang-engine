package com.wanxiang.engine.repo;

import com.wanxiang.engine.adapter.persistence.entity.ArcEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ArcRepo extends JpaRepository<ArcEntity, String> {
    List<ArcEntity> findByStatus(String status);
}
