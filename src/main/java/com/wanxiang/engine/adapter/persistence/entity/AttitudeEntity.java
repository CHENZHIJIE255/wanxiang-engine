package com.wanxiang.engine.adapter.persistence.entity;

import jakarta.persistence.*;
import lombok.*;

/** attitudes 表的 JPA 实体；领域模型为 domain.actor.Attitude。 */
@Entity
@Table(name = "attitudes", indexes = @Index(name = "idx_att_pair", columnList = "observerId,targetId"))
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AttitudeEntity {

    @Id
    @Column(length = 16)
    private String id;

    @Column(nullable = false, length = 16)
    private String observerId;

    @Column(nullable = false, length = 16)
    private String targetId;

    @Column(length = 256)
    private String deed;

    private double sentiment;
    private double confidence;

    @Column(length = 128)
    private String source;

    @Column(length = 16)
    private String eventId;

    private int day;
}
