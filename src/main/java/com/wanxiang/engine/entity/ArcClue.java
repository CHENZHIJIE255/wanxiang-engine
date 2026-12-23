package com.wanxiang.engine.entity;

import jakarta.persistence.*;
import lombok.*;

/** 支线线索：只在节点解锁后才可见 */
@Entity
@Table(name = "arc_clues", indexes = @Index(name = "idx_clue_arc", columnList = "arcId"))
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class ArcClue {

    @Id
    @Column(length = 16)
    private String id;

    @Column(nullable = false, length = 16)
    private String arcId;

    @Column(length = 16)
    private String nodeId;

    @Column(length = 512)
    private String content;

    private boolean unlocked;
}
