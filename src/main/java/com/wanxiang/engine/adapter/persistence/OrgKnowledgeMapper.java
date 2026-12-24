package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.OrgKnowledgeEntity;
import com.wanxiang.engine.domain.content.OrgKnowledge;
import org.springframework.stereotype.Component;

/** OrgKnowledge 领域模型与 org_knowledge JPA 实体映射器。 */
@Component
public class OrgKnowledgeMapper {

    public OrgKnowledge toDomain(OrgKnowledgeEntity e) {
        if (e == null) return null;
        return OrgKnowledge.builder().id(e.getId()).orgId(e.getOrgId()).factId(e.getFactId())
                .minClearance(e.getMinClearance()).source(e.getSource()).confidence(e.getConfidence()).build();
    }

    public OrgKnowledgeEntity toEntity(OrgKnowledge k) {
        if (k == null) return null;
        return OrgKnowledgeEntity.builder().id(k.getId()).orgId(k.getOrgId()).factId(k.getFactId())
                .minClearance(k.getMinClearance()).source(k.getSource()).confidence(k.getConfidence()).build();
    }
}
