package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.entity.Attitude;
import com.wanxiang.engine.repo.AttitudeRepo;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JpaAttitudeStoreTest {

    @Test
    void delegatesSaveAndPairQueryWithBlankGuards() {
        AttitudeRepo repo = mock(AttitudeRepo.class);
        JpaAttitudeStore store = new JpaAttitudeStore(repo);
        Attitude attitude = Attitude.builder().id("a1").observerId("c_a").targetId("c_b").deed("helped").build();
        when(repo.save(attitude)).thenReturn(attitude);
        when(repo.findByObserverIdAndTargetId("c_a", "c_b")).thenReturn(List.of(attitude));

        assertSame(attitude, store.save(attitude));
        assertEquals(1, store.findByObserverIdAndTargetId("c_a", "c_b").size());
        assertTrue(store.findByObserverIdAndTargetId(" ", "c_b").isEmpty());
        assertTrue(store.findByObserverIdAndTargetId("c_a", null).isEmpty());
        verify(repo, never()).findByObserverIdAndTargetId(" ", "c_b");
    }
}
