package com.wanxiang.engine.entity;

import jakarta.persistence.*;
import lombok.*;

/** 组织层面的知识条目，带最低密级 */
@Entity
@Table(name = "org_knowledge", indexes = @Index(name = "idx_ok_org", columnList = "orgId"))
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class OrgKnowledge {

    @Id
    @Column(length = 16)
    private String id;

    @Column(nullable = false, length = 16)
    private String orgId;

    /** 对应事实 / 信念 id */
    @Column(nullable = false, length = 16)
    private String factId;

    /** 需要的最低密级 */
    private int minClearance;

    /** 来源：电报 / 档案 / 线人 */
    @Column(length = 128)
    private String source;

    private double confidence;
}
