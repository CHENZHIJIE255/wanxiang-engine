package com.wanxiang.engine.entity;

import lombok.*;

import java.io.Serializable;

/** EventActor 的联合主键 */
@Getter @Setter @NoArgsConstructor @AllArgsConstructor
@EqualsAndHashCode
public class EventActorId implements Serializable {
    private String eventId;
    private String actorId;
    private EventRole role;
}
