package com.wanxiang.engine.repo;

import com.wanxiang.engine.adapter.persistence.entity.SaveStateEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SaveRepo extends JpaRepository<SaveStateEntity, String> {
}
