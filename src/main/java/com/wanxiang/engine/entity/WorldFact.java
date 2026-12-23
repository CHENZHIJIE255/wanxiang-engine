package com.wanxiang.engine.entity;

import jakarta.persistence.*;
import lombok.*;

/** 世界真相表：客观事实，可带解锁节点 */
@Entity
@Table(name = "world_facts")
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class WorldFact {

    @Id
    @Column(length = 16)
    private String id;

    @Column(nullable = false, length = 1024)
    private String text;

    /** 直到哪个节点才允许被模型引用；null 表示一开始就可见 */
    @Column(length = 16)
    private String lockedUntil;

    /** 逗号分隔的关键词：未解锁前叙事里出现即视为泄露 */
    @Column(length = 512)
    private String keywords;
}
