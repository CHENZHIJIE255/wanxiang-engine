package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.ActorEntity;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.repo.ActorRepo;
import org.junit.jupiter.api.Test;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class JpaActorStoreTest {

    private final ActorMapper mapper = new ActorMapper();

    @Test
    void rejectsStaleVersionOnUpdate() {
        ActorRepo repo = mock(ActorRepo.class);
        ActorEntity existing = ActorEntity.builder().id("c_hero").kind(ActorKind.INDIVIDUAL).name("Hero")
                .version(2L).templates(new java.util.ArrayList<>()).data(new LinkedHashMap<>()).build();
        when(repo.findById("c_hero")).thenReturn(Optional.of(existing));
        JpaActorStore store = new JpaActorStore(repo, mapper);

        Actor stale = Actor.builder().id("c_hero").kind(ActorKind.INDIVIDUAL).name("Stale").version(1L)
                .templates(new java.util.ArrayList<>()).data(new LinkedHashMap<>()).build();
        assertThrows(ObjectOptimisticLockingFailureException.class, () -> store.save(stale));
        verify(repo, never()).save(any());
    }

    @Test
    void savesMatchingVersionAndMapsFindByName() {
        ActorRepo repo = mock(ActorRepo.class);
        ActorEntity existing = ActorEntity.builder().id("c_hero").kind(ActorKind.INDIVIDUAL).name("Hero")
                .version(2L).templates(new java.util.ArrayList<>()).data(new LinkedHashMap<>()).build();
        when(repo.findById("c_hero")).thenReturn(Optional.of(existing));
        when(repo.findByName("Hero")).thenReturn(Optional.of(existing));
        when(repo.save(any(ActorEntity.class))).thenAnswer(inv -> {
            ActorEntity e = inv.getArgument(0);
            e.setVersion(3L);
            return e;
        });
        JpaActorStore store = new JpaActorStore(repo, mapper);

        Actor changed = Actor.builder().id("c_hero").kind(ActorKind.INDIVIDUAL).name("Hero")
                .version(2L).templates(new java.util.ArrayList<>())
                .data(new LinkedHashMap<>(java.util.Map.of("role", "clerk"))).build();
        Actor saved = store.save(changed);
        assertEquals(3L, saved.getVersion());
        assertEquals("clerk", saved.getData().get("role"));
        assertEquals("c_hero", store.findByName("Hero").orElseThrow().getId());
        assertTrue(store.findByName("Missing").isEmpty());
    }
}
