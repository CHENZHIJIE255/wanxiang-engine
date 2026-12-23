package com.wanxiang.engine.entity;

import jakarta.persistence.*;
import lombok.*;

/** 事件与角色的关系：决定“谁记得这件事” */
@Entity
@Table(name = "event_actors", indexes = @Index(name = "idx_ea_actor", columnList = "actorId"))
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
@IdClass(EventActorId.class)
public class EventActor {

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
