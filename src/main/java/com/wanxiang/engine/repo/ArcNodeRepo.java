package com.wanxiang.engine.repo;

import com.wanxiang.engine.entity.ArcNode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ArcNodeRepo extends JpaRepository<ArcNode, String> {
    List<ArcNode> findByArcIdOrderByOrdAsc(String arcId);
}
