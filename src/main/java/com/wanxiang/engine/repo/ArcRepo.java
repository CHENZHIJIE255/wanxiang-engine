package com.wanxiang.engine.repo;

import com.wanxiang.engine.entity.Arc;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ArcRepo extends JpaRepository<Arc, String> {
    List<Arc> findByStatus(String status);
}
