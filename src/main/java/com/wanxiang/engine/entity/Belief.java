package com.wanxiang.engine.entity;

import jakarta.persistence.*;
import lombok.*;

/** 角色“以为”的事实：可与真相不一致 */
@Entity
@Table(name = "beliefs", indexes = @Index(name = "idx_belief_holder", columnList = "holderId"))
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class Belief {

    @Id
    @Column(length = 16)
    private String id;

    /** 谁信（actor id） */
    @Column(nullable = false, length = 16)
    private String holderId;

    @Column(nullable = false, length = 512)
    private String text;

    @Enumerated(EnumType.STRING)
    @Column(length = 24)
    private BeliefLayer layer;

    /** 0~1 确定度；反例只降不直接翻面 */
    private double certainty;

    @Enumerated(EnumType.STRING)
    @Column(length = 12)
    private TruthValue truthValue;

    /** 亲历 / 某人转述 / 传闻 / 模板 */
    @Column(length = 128)
    private String source;

    /** 核心世界观若为 false，则不参与证据检验 */
    @Builder.Default
    private boolean falsifiable = true;

    /** 可选：对应世界事实 id */
    @Column(length = 16)
    private String factId;
}
