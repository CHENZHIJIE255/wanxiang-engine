package com.wanxiang.engine.adapter.persistence.entity;

import com.wanxiang.engine.domain.shared.BeliefLayer;
import com.wanxiang.engine.domain.shared.TruthValue;
import jakarta.persistence.*;
import lombok.*;

/** beliefs 表的 JPA 实体；领域模型为 domain.actor.Belief。 */
@Entity
@Table(name = "beliefs", indexes = @Index(name = "idx_belief_holder", columnList = "holderId"))
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BeliefEntity {

    @Id
    @Column(length = 16)
    private String id;

    @Column(nullable = false, length = 16)
    private String holderId;

    @Column(nullable = false, length = 512)
    private String text;

    @Enumerated(EnumType.STRING)
    @Column(length = 24)
    private BeliefLayer layer;

    private double certainty;

    @Enumerated(EnumType.STRING)
    @Column(length = 12)
    private TruthValue truthValue;

    @Column(length = 128)
    private String source;

    @Builder.Default
    private boolean falsifiable = true;

    @Column(length = 16)
    private String factId;
}
