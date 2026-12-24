package com.wanxiang.engine.repo;

import com.wanxiang.engine.adapter.persistence.entity.OrgKnowledgeEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OrgKnowledgeRepo extends JpaRepository<OrgKnowledgeEntity, String> {
    List<OrgKnowledgeEntity> findByOrgIdAndMinClearanceLessThanEqual(String orgId, int clearance);
}
