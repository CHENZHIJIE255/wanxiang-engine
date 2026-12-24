package com.wanxiang.engine.adapter.persistence.entity;

import jakarta.persistence.*;
import lombok.*;

/** org_knowledge 表的 JPA 实体；领域模型为 domain.content.OrgKnowledge。 */
@Entity
@Table(name = "org_knowledge", indexes = @Index(name = "idx_ok_org", columnList = "orgId"))
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrgKnowledgeEntity {

    @Id
    @Column(length = 16)
    private String id;

    @Column(nullable = false, length = 16)
    private String orgId;

    @Column(nullable = false, length = 16)
    private String factId;

    private int minClearance;

    @Column(length = 128)
    private String source;

    private double confidence;
}
