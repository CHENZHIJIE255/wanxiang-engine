package com.wanxiang.engine.adapter.persistence.entity;

import com.wanxiang.engine.domain.shared.EventRole;
import jakarta.persistence.*;
import lombok.*;

/** event_actors 表的 JPA 实体；领域模型为 domain.event.EventActor。 */
@Entity
@Table(name = "event_actors", indexes = @Index(name = "idx_ea_actor", columnList = "actorId"))
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@IdClass(EventActorId.class)
public class EventActorEntity {

    @Id
    @Column(length = 16)
    private String eventId;

    @Id
    @Column(length = 16)
    private String actorId;

    @Id
    @Enumerated(EnumType.STRING)
    @Column(length = 12)
    private EventRole role;
}
