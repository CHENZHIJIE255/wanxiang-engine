package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.EventActorEntity;
import com.wanxiang.engine.domain.event.EventActor;
import com.wanxiang.engine.domain.shared.EventRole;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EventActorMapperTest {

    private final EventActorMapper mapper = new EventActorMapper();

    @Test
    void mapsAllFieldsBothWays() {
        EventActorEntity entity = EventActorEntity.builder()
                .eventId("e1").actorId("c_hero").role(EventRole.WITNESS).build();
        EventActor domain = mapper.toDomain(entity);
        assertEquals("e1", domain.getEventId());
        assertEquals("c_hero", domain.getActorId());
        assertEquals(EventRole.WITNESS, domain.getRole());
        EventActorEntity back = mapper.toEntity(domain);
        assertNotSame(entity, back);
        assertEquals(entity.getEventId(), back.getEventId());
        assertEquals(entity.getActorId(), back.getActorId());
        assertEquals(entity.getRole(), back.getRole());
        assertNull(mapper.toDomain(null));
        assertNull(mapper.toEntity(null));
    }
}
