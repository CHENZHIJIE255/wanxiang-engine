package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.EventEntity;
import com.wanxiang.engine.domain.event.Event;
import com.wanxiang.engine.domain.shared.Scope;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EventMapperTest {

    private final EventMapper mapper = new EventMapper();

    @Test
    void mapsAllFieldsBothWays() {
        EventEntity entity = EventEntity.builder()
                .id("e1").day(2).hour(3).minute(4).regionId("r_dock").placeId("p_warehouse")
                .summary("signal found").importance(0.75).scope(Scope.LOCAL).turnNo(6).raw("{\"a\":1}")
                .build();

        Event domain = mapper.toDomain(entity);
        assertEquals("e1", domain.getId());
        assertEquals(2, domain.getDay());
        assertEquals(3, domain.getHour());
        assertEquals(4, domain.getMinute());
        assertEquals("r_dock", domain.getRegionId());
        assertEquals("p_warehouse", domain.getPlaceId());
        assertEquals("signal found", domain.getSummary());
        assertEquals(0.75, domain.getImportance());
        assertEquals(Scope.LOCAL, domain.getScope());
        assertEquals(6, domain.getTurnNo());
        assertEquals("{\"a\":1}", domain.getRaw());

        EventEntity back = mapper.toEntity(domain);
        assertNotSame(entity, back);
        assertEquals(entity.getId(), back.getId());
        assertEquals(entity.getSummary(), back.getSummary());
        assertEquals(entity.getScope(), back.getScope());
        assertEquals(entity.getTurnNo(), back.getTurnNo());
        assertNull(mapper.toDomain(null));
        assertNull(mapper.toEntity(null));
    }
}
