package com.wanxiang.engine.entity;

import jakarta.persistence.*;
import lombok.*;

/** 角色属于哪个组织，带密级；一个角色可挂多个组织 */
@Entity
@Table(name = "memberships", indexes = {
        @Index(name = "idx_member_actor", columnList = "actorId"),
        @Index(name = "idx_member_org", columnList = "orgId")
})
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class Membership {

    @Id
    @Column(length = 16)
    private String id;

    @Column(nullable = false, length = 16)
    private String actorId;

    /** 组织 actor id（kind = FACTION） */
    @Column(nullable = false, length = 16)
    private String orgId;

    /** 身份：外勤特工 / 线人 / 联络官 */
    @Column(length = 32)
    private String role;

    /** 密级：1 公开 2 内部 3 机密 4 绝密 */
    private int clearance;

    private int sinceDay;
}
