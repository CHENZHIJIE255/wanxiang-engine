package com.wanxiang.engine.adapter.persistence.entity;

import jakarta.persistence.*;
import lombok.*;

/** arc_clues 表的 JPA 实体；领域模型为 domain.arc.ArcClue。 */
@Entity
@Table(name = "arc_clues", indexes = @Index(name = "idx_clue_arc", columnList = "arcId"))
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ArcClueEntity {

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
