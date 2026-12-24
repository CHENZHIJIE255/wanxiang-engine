package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.BeliefEntity;
import com.wanxiang.engine.adapter.persistence.entity.ThreadItemEntity;
import com.wanxiang.engine.domain.actor.Belief;
import com.wanxiang.engine.domain.thread.ThreadItem;
import com.wanxiang.engine.repo.BeliefRepo;
import com.wanxiang.engine.repo.ThreadRepo;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class JpaBeliefThreadStoreTest {

    @Test
    void mapsBeliefQueriesAndThreads() {
        BeliefRepo beliefRepo = mock(BeliefRepo.class);
        JpaBeliefStore beliefStore = new JpaBeliefStore(beliefRepo, new BeliefMapper());
        BeliefEntity be = BeliefEntity.builder().id("b1").holderId("c_a").text("text").build();
        when(beliefRepo.save(any(BeliefEntity.class))).thenReturn(be);
        when(beliefRepo.findByHolderId("c_a")).thenReturn(List.of(be));
        when(beliefRepo.findById("b1")).thenReturn(Optional.of(be));
        Belief saved = beliefStore.save(Belief.builder().id("b1").holderId("c_a").text("text").build());
        assertEquals("text", saved.getText());
        assertEquals(1, beliefStore.findByHolderId("c_a").size());
        assertTrue(beliefStore.findByHolderId(" ").isEmpty());
        beliefStore.delete(saved);
        verify(beliefRepo).delete(be);

        ThreadRepo threadRepo = mock(ThreadRepo.class);
        JpaThreadStore threadStore = new JpaThreadStore(threadRepo, new ThreadItemMapper());
        ThreadItemEntity te = ThreadItemEntity.builder().id("t1").text("promise").status("open").build();
        when(threadRepo.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));
        when(threadRepo.findAll()).thenReturn(List.of(te));
        List<ThreadItem> savedThreads = threadStore.saveAll(List.of(ThreadItem.builder().id("t1").text("promise").status("open").build()));
        assertEquals("promise", savedThreads.get(0).getText());
        assertEquals(1, threadStore.findAll().size());
    }
}
