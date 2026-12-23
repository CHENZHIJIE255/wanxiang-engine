package com.wanxiang.engine.repo;

import com.wanxiang.engine.entity.OrgKnowledge;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OrgKnowledgeRepo extends JpaRepository<OrgKnowledge, String> {
    List<OrgKnowledge> findByOrgIdAndMinClearanceLessThanEqual(String orgId, int clearance);
}
