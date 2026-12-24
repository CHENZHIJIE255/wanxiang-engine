package com.wanxiang.engine.adapter.persistence.entity;

import com.wanxiang.engine.domain.shared.Scope;
import jakarta.persistence.*;
import lombok.*;

/** events 表的 JPA 实体；领域模型为 domain.event.Event。 */
@Entity
@Table(name = "events", indexes = {
        @Index(name = "idx_event_time", columnList = "day,hour,minute"),
        @Index(name = "idx_event_region", columnList = "regionId")
})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EventEntity {

    @Id
    @Column(length = 16)
    private String id;

    private int day;
    private int hour;
    private int minute;

    @Column(length = 16)
    private String regionId;

    @Column(length = 16)
    private String placeId;

    @Column(nullable = false, length = 1024)
    private String summary;

    private double importance;

    @Enumerated(EnumType.STRING)
    @Column(length = 12)
    private Scope scope;

    private Integer turnNo;

    @Column(columnDefinition = "CLOB")
    private String raw;
}
