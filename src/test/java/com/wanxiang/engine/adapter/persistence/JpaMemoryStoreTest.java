package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.MemoryEntity;
import com.wanxiang.engine.domain.event.Memory;
import com.wanxiang.engine.repo.MemoryRepo;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class JpaMemoryStoreTest {

    @Test
    void mapsMemoryAndFiltersBlankQueries() {
        MemoryRepo repo = mock(MemoryRepo.class);
        JpaMemoryStore store = new JpaMemoryStore(repo, new MemoryMapper());

        MemoryEntity entity = MemoryEntity.builder().id("m1").actorId("c_hero").eventId("e1")
                .note("signal").salience(0.8).subjectIds(",c_hero,").kind("note").keywords("signal").build();
        when(repo.save(any(MemoryEntity.class))).thenReturn(entity);
        when(repo.findById("m1")).thenReturn(Optional.of(entity));
        when(repo.findByActorIdOrderBySalienceDesc("c_hero")).thenReturn(List.of(entity));
        when(repo.findByActorIdAndSubjectIdsContainingOrderBySalienceDesc("c_hero", ",c_hero,")).thenReturn(List.of(entity));

        Memory saved = store.save(Memory.builder().id("m1").actorId("c_hero").eventId("e1")
                .note("signal").salience(0.8).subjectIds(",c_hero,").kind("note").keywords("signal").build());
        assertEquals("signal", saved.getNote());
        assertNotSame(entity, saved);
        assertTrue(store.findById(" ").isEmpty());
        assertTrue(store.findByActorIdOrderBySalienceDesc(" ").isEmpty());
        assertTrue(store.findByActorIdAndSubjectIdsContainingOrderBySalienceDesc(" ", ",c_hero,").isEmpty());
        assertEquals("note", store.findById("m1").orElseThrow().getKind());
        assertEquals(1, store.findByActorIdOrderBySalienceDesc("c_hero").size());
        assertEquals(1, store.findByActorIdAndSubjectIdsContainingOrderBySalienceDesc("c_hero", ",c_hero,").size());

        MemoryEntity existing = MemoryEntity.builder().id("m1").actorId("c_hero").eventId("e1").build();
        when(repo.findById("m1")).thenReturn(Optional.of(existing));
        store.delete(saved);
        verify(repo).delete(existing);
    }
}
