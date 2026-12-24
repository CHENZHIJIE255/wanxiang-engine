package com.wanxiang.engine.adapter.persistence.entity;

import jakarta.persistence.*;
import lombok.*;

/** memories 表的 JPA 实体；领域模型为 domain.event.Memory。 */
@Entity
@Table(name = "memories", indexes = {
        @Index(name = "idx_mem_actor", columnList = "actorId"),
        @Index(name = "idx_mem_event", columnList = "eventId")
})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MemoryEntity {

    @Id
    @Column(length = 16)
    private String id;

    @Column(nullable = false, length = 16)
    private String actorId;

    @Column(nullable = false, length = 16)
    private String eventId;

    @Column(length = 512)
    private String note;

    @Column(length = 32)
    private String emotion;

    private double salience;

    private int day;
    private int hour;
    private int minute;

    private boolean important;

    @Column(nullable = false, length = 256)
    @Builder.Default
    private String subjectIds = "";

    @Column(nullable = false, length = 16)
    @Builder.Default
    private String kind = "event";

    @Column(nullable = false, length = 512)
    @Builder.Default
    private String keywords = "";

    private Integer turnNo;
}
