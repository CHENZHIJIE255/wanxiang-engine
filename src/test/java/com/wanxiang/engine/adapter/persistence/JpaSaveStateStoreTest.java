package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.SaveStateEntity;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.repo.SaveRepo;
import org.junit.jupiter.api.Test;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class JpaSaveStateStoreTest {

    private final SaveStateMapper mapper = new SaveStateMapper();

    @Test
    void rejectsStaleVersionOnUpdate() {
        SaveRepo repo = mock(SaveRepo.class);
        SaveStateEntity existing = SaveStateEntity.builder().slot("slot1").version(2L)
                .data(new LinkedHashMap<>()).build();
        when(repo.findById("slot1")).thenReturn(Optional.of(existing));
        JpaSaveStateStore store = new JpaSaveStateStore(repo, mapper);

        SaveState stale = SaveState.builder().slot("slot1").version(1L).data(new LinkedHashMap<>()).build();
        assertThrows(ObjectOptimisticLockingFailureException.class, () -> store.save(stale));
        verify(repo, never()).save(any());
    }

    @Test
    void savesMatchingVersionAndReturnsUpdatedDomainCopy() {
        SaveRepo repo = mock(SaveRepo.class);
        SaveStateEntity existing = SaveStateEntity.builder().slot("slot1").version(2L)
                .data(new LinkedHashMap<>()).build();
        when(repo.findById("slot1")).thenReturn(Optional.of(existing));
        when(repo.save(any(SaveStateEntity.class))).thenAnswer(inv -> {
            SaveStateEntity e = inv.getArgument(0);
            e.setVersion(3L);
            return e;
        });
        JpaSaveStateStore store = new JpaSaveStateStore(repo, mapper);

        SaveState state = SaveState.builder().slot("slot1").day(4).version(2L)
                .data(new LinkedHashMap<>(java.util.Map.of("turnNo", 3))).build();
        SaveState saved = store.save(state);
        assertEquals(3L, state.getVersion());
        assertEquals(3L, saved.getVersion());
        assertEquals(4, saved.getDay());
        assertEquals(3, saved.getData().get("turnNo"));
        verify(repo).save(existing);
    }

    @Test
    void findReturnsDetachedCopy() {
        SaveRepo repo = mock(SaveRepo.class);
        SaveStateEntity entity = SaveStateEntity.builder().slot("slot1").version(1L)
                .data(new LinkedHashMap<>(java.util.Map.of("facts", new java.util.ArrayList<>(List.of("f1"))))).build();
        when(repo.findById("slot1")).thenReturn(Optional.of(entity));
        JpaSaveStateStore store = new JpaSaveStateStore(repo, mapper);

        SaveState copy = store.find("slot1").orElseThrow();
        ((List<String>) copy.getData().get("facts")).add("f2");
        assertEquals(List.of("f1"), entity.getData().get("facts"));
        assertTrue(store.find("missing").isEmpty());
    }
}
