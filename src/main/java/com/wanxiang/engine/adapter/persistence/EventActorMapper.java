package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.EventActorEntity;
import com.wanxiang.engine.domain.event.EventActor;
import org.springframework.stereotype.Component;

/** EventActor 领域模型与 JPA EventActorEntity 的映射器。 */
@Component
public class EventActorMapper {

    public EventActor toDomain(EventActorEntity e) {
        if (e == null) return null;
        return EventActor.builder()
                .eventId(e.getEventId()).actorId(e.getActorId()).role(e.getRole())
                .build();
    }

    public EventActorEntity toEntity(EventActor e) {
        if (e == null) return null;
        return EventActorEntity.builder()
                .eventId(e.getEventId()).actorId(e.getActorId()).role(e.getRole())
                .build();
    }
}
