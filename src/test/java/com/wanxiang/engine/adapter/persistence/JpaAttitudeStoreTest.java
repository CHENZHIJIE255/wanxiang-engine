package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.AttitudeEntity;
import com.wanxiang.engine.domain.actor.Attitude;
import com.wanxiang.engine.repo.AttitudeRepo;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class JpaAttitudeStoreTest {

    @Test
    void delegatesAndMapsWithBlankGuards() {
        AttitudeRepo repo = mock(AttitudeRepo.class);
        JpaAttitudeStore store = new JpaAttitudeStore(repo, new AttitudeMapper());
        AttitudeEntity entity = AttitudeEntity.builder().id("a1").observerId("c_a").targetId("c_b").deed("helped").day(2).build();
        when(repo.save(any(AttitudeEntity.class))).thenReturn(entity);
        when(repo.findAll()).thenReturn(List.of(entity));
        when(repo.findByObserverIdAndTargetId("c_a", "c_b")).thenReturn(List.of(entity));
        when(repo.findById("a1")).thenReturn(java.util.Optional.of(entity));
        when(repo.count()).thenReturn(1L);

        Attitude saved = store.save(Attitude.builder().id("a1").observerId("c_a").targetId("c_b").deed("helped").build());
        assertEquals("helped", saved.getDeed());
        assertNotSame(entity, saved);
        assertEquals(1, store.findAll().size());
        assertEquals(1L, store.count());
        assertEquals(1, store.findByObserverIdAndTargetId("c_a", "c_b").size());
        assertTrue(store.findByObserverIdAndTargetId(" ", "c_b").isEmpty());
        assertTrue(store.findByObserverIdAndTargetId("c_a", null).isEmpty());
        verify(repo, never()).findByObserverIdAndTargetId(" ", "c_b");
        store.delete(saved);
        verify(repo).delete(entity);
    }
}
