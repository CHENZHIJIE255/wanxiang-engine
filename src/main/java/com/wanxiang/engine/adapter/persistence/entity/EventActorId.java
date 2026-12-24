package com.wanxiang.engine.adapter.persistence.entity;

import com.wanxiang.engine.domain.shared.EventRole;
import lombok.*;

import java.io.Serializable;

/** EventActorEntity 的联合主键（持久化细节，不属于领域模型）。 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class EventActorId implements Serializable {
    private String eventId;
    private String actorId;
    private EventRole role;
}
