package com.wanxiang.engine.repo;

import com.wanxiang.engine.adapter.persistence.entity.ThreadItemEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ThreadRepo extends JpaRepository<ThreadItemEntity, String> {
    List<ThreadItemEntity> findByStatus(String status);
}
