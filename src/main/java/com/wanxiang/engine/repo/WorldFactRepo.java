package com.wanxiang.engine.repo;

import com.wanxiang.engine.adapter.persistence.entity.WorldFactEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WorldFactRepo extends JpaRepository<WorldFactEntity, String> {
}
