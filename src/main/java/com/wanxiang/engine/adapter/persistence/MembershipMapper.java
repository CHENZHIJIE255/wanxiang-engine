package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.MembershipEntity;
import com.wanxiang.engine.domain.content.Membership;
import org.springframework.stereotype.Component;

/** Membership 领域模型与 memberships JPA 实体映射器。 */
@Component
public class MembershipMapper {

    public Membership toDomain(MembershipEntity e) {
        if (e == null) return null;
        return Membership.builder().id(e.getId()).actorId(e.getActorId()).orgId(e.getOrgId())
                .role(e.getRole()).clearance(e.getClearance()).sinceDay(e.getSinceDay()).build();
    }

    public MembershipEntity toEntity(Membership m) {
        if (m == null) return null;
        return MembershipEntity.builder().id(m.getId()).actorId(m.getActorId()).orgId(m.getOrgId())
                .role(m.getRole()).clearance(m.getClearance()).sinceDay(m.getSinceDay()).build();
    }
}
