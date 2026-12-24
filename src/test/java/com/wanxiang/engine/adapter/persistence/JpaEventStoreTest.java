package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.EventActorEntity;
import com.wanxiang.engine.adapter.persistence.entity.EventActorId;
import com.wanxiang.engine.adapter.persistence.entity.EventEntity;
import com.wanxiang.engine.domain.event.Event;
import com.wanxiang.engine.domain.event.EventActor;
import com.wanxiang.engine.domain.shared.EventRole;
import com.wanxiang.engine.repo.EventActorRepo;
import com.wanxiang.engine.repo.EventRepo;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class JpaEventStoreTest {

    @Test
    void mapsEventAndEventActorThroughEntities() {
        EventRepo eventRepo = mock(EventRepo.class);
        EventActorRepo eventActorRepo = mock(EventActorRepo.class);
        JpaEventStore store = new JpaEventStore(eventRepo, eventActorRepo, new EventMapper(), new EventActorMapper());

        EventEntity savedEntity = EventEntity.builder().id("e1").day(1).summary("signal").importance(0.5).build();
        when(eventRepo.save(any(EventEntity.class))).thenReturn(savedEntity);
        when(eventRepo.findById("e1")).thenReturn(Optional.of(savedEntity));
        when(eventActorRepo.findByActorId("c_hero")).thenReturn(List.of(
                EventActorEntity.builder().eventId("e1").actorId("c_hero").role(EventRole.ACTOR).build()));
        when(eventActorRepo.findByEventId("e1")).thenReturn(List.of(
                EventActorEntity.builder().eventId("e1").actorId("c_npc").role(EventRole.WITNESS).build()));
        when(eventActorRepo.save(any(EventActorEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        Event saved = store.save(Event.builder().id("e1").day(1).summary("signal").importance(0.5).build());
        assertEquals("signal", saved.getSummary());
        assertNotSame(savedEntity, saved);
        assertTrue(store.findById("e1").isPresent());
        assertTrue(store.findById("  ").isEmpty());
        assertTrue(store.findEventActorsByActorId(" ").isEmpty());
        assertTrue(store.findEventActorsByEventId(" ").isEmpty());

        List<EventActor> byActor = store.findEventActorsByActorId("c_hero");
        assertEquals(1, byActor.size());
        assertEquals(EventRole.ACTOR, byActor.get(0).getRole());
        assertEquals(EventRole.WITNESS, store.findEventActorsByEventId("e1").get(0).getRole());

        EventActor mapped = store.saveEventActor(
                EventActor.builder().eventId("e1").actorId("c_hero").role(EventRole.ACTOR).build());
        assertEquals("c_hero", mapped.getActorId());

        store.deleteEventActor(EventActor.builder().eventId("e1").actorId("c_hero").role(EventRole.ACTOR).build());
        verify(eventActorRepo).deleteById(new EventActorId("e1", "c_hero", EventRole.ACTOR));
        verify(eventRepo).findById("e1");
    }
}
