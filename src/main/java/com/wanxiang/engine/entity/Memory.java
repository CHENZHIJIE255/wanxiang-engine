package com.wanxiang.engine.entity;

import jakarta.persistence.*;
import lombok.*;

/** 角色的主观记忆：由事件按可见性分发生成 */
@Entity
@Table(name = "memories", indexes = {
        @Index(name = "idx_mem_actor", columnList = "actorId"),
        @Index(name = "idx_mem_event", columnList = "eventId")
})
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class Memory {

    @Id
    @Column(length = 16)
    private String id;

    @Column(nullable = false, length = 16)
    private String actorId;

    @Column(nullable = false, length = 16)
    private String eventId;

    /** 他主观怎么记（可带偏差） */
    @Column(length = 512)
    private String note;

    @Column(length = 32)
    private String emotion;

    /** 0~1 记忆强度，检索时加权 */
    private double salience;

    private int day;
    private int hour;
    private int minute;

    /** 关键记忆，不衰减 */
    private boolean important;

    /** 相关角色 id 列表（逗号包围的规范格式，如 ",c_a,c_b,"），用于按对象检索“A 对 B 的记忆” */
    @Column(length = 256)
    @Builder.Default
    private String subjectIds = "";

    /** 记忆类型：event / note / offscreen 等 */
    @Column(length = 16)
    @Builder.Default
    private String kind = "event";

    /** 关键词（逗号分隔，供检索/工具查询） */
    @Column(length = 512)
    @Builder.Default
    private String keywords = "";

    /** 产生该记忆的回合（历史存档可能为 null，兼容 H2 ALTER ADD COLUMN） */
    private Integer turnNo;
}
