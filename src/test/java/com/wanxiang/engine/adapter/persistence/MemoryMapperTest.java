package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.MemoryEntity;
import com.wanxiang.engine.domain.event.Memory;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MemoryMapperTest {

    private final MemoryMapper mapper = new MemoryMapper();

    @Test
    void mapsAllFieldsAndKeepsDefaults() {
        MemoryEntity entity = MemoryEntity.builder()
                .id("m1").actorId("c_hero").eventId("e1").note("saw the signal").emotion("uneasy")
                .salience(0.9).day(2).hour(3).minute(4).important(true)
                .subjectIds(",c_hero,").kind("note").keywords("signal,harbor").turnNo(5).build();

        Memory domain = mapper.toDomain(entity);
        assertEquals("m1", domain.getId());
        assertEquals("c_hero", domain.getActorId());
        assertEquals("e1", domain.getEventId());
        assertEquals("saw the signal", domain.getNote());
        assertEquals("uneasy", domain.getEmotion());
        assertEquals(0.9, domain.getSalience());
        assertEquals(2, domain.getDay());
        assertEquals(4, domain.getMinute());
        assertTrue(domain.isImportant());
        assertEquals(",c_hero,", domain.getSubjectIds());
        assertEquals("note", domain.getKind());
        assertEquals("signal,harbor", domain.getKeywords());
        assertEquals(5, domain.getTurnNo());

        MemoryEntity back = mapper.toEntity(domain);
        assertNotSame(entity, back);
        assertEquals(entity.getActorId(), back.getActorId());
        assertEquals(entity.getSubjectIds(), back.getSubjectIds());
        assertEquals(entity.getKind(), back.getKind());
        assertEquals(entity.getKeywords(), back.getKeywords());

        Memory defaults = mapper.toDomain(MemoryEntity.builder().id("m2").actorId("c_a").eventId("e2").build());
        assertEquals("", defaults.getSubjectIds());
        assertEquals("event", defaults.getKind());
        assertEquals("", defaults.getKeywords());
        assertNull(mapper.toDomain(null));
        assertNull(mapper.toEntity(null));
    }
}
