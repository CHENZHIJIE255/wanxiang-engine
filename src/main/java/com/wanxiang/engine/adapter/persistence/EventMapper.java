package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.EventEntity;
import com.wanxiang.engine.domain.event.Event;
import org.springframework.stereotype.Component;

/** Event 领域模型与 JPA EventEntity 的映射器。 */
@Component
public class EventMapper {

    public Event toDomain(EventEntity e) {
        if (e == null) return null;
        return Event.builder()
                .id(e.getId()).day(e.getDay()).hour(e.getHour()).minute(e.getMinute())
                .regionId(e.getRegionId()).placeId(e.getPlaceId()).summary(e.getSummary())
                .importance(e.getImportance()).scope(e.getScope()).turnNo(e.getTurnNo()).raw(e.getRaw())
                .build();
    }

    public EventEntity toEntity(Event e) {
        if (e == null) return null;
        return EventEntity.builder()
                .id(e.getId()).day(e.getDay()).hour(e.getHour()).minute(e.getMinute())
                .regionId(e.getRegionId()).placeId(e.getPlaceId()).summary(e.getSummary())
                .importance(e.getImportance()).scope(e.getScope()).turnNo(e.getTurnNo()).raw(e.getRaw())
                .build();
    }
}
