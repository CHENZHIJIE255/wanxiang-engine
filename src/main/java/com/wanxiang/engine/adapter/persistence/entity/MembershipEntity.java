package com.wanxiang.engine.adapter.persistence.entity;

import jakarta.persistence.*;
import lombok.*;

/** memberships 表的 JPA 实体；领域模型为 domain.content.Membership。 */
@Entity
@Table(name = "memberships", indexes = {
        @Index(name = "idx_member_actor", columnList = "actorId"),
        @Index(name = "idx_member_org", columnList = "orgId")
})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MembershipEntity {

    @Id
    @Column(length = 16)
    private String id;

    @Column(nullable = false, length = 16)
    private String actorId;

    @Column(nullable = false, length = 16)
    private String orgId;

    @Column(length = 32)
    private String role;

    private int clearance;
    private int sinceDay;
}
