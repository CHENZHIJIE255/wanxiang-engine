package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.ArcClueEntity;
import com.wanxiang.engine.adapter.persistence.entity.ArcEntity;
import com.wanxiang.engine.adapter.persistence.entity.ArcNodeEntity;
import com.wanxiang.engine.domain.arc.Arc;
import com.wanxiang.engine.domain.arc.ArcClue;
import com.wanxiang.engine.domain.arc.ArcNode;
import com.wanxiang.engine.repo.ArcClueRepo;
import com.wanxiang.engine.repo.ArcNodeRepo;
import com.wanxiang.engine.repo.ArcRepo;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class JpaArcStoreTest {

    @Test
    void mapsArcNodeAndClueThroughEntities() {
        ArcRepo arcRepo = mock(ArcRepo.class);
        ArcNodeRepo nodeRepo = mock(ArcNodeRepo.class);
        ArcClueRepo clueRepo = mock(ArcClueRepo.class);
        JpaArcStore store = new JpaArcStore(arcRepo, nodeRepo, clueRepo,
                new ArcMapper(), new ArcNodeMapper(), new ArcClueMapper());

        ArcEntity arcEntity = ArcEntity.builder().id("arc1").title("Arc").data(Map.of("k", "v")).build();
        ArcNodeEntity nodeEntity = ArcNodeEntity.builder().id("n1").arcId("arc1").ord(1).build();
        ArcClueEntity clueEntity = ArcClueEntity.builder().id("cl1").arcId("arc1").nodeId("n1").build();
        when(arcRepo.save(any(ArcEntity.class))).thenReturn(arcEntity);
        when(arcRepo.findById("arc1")).thenReturn(Optional.of(arcEntity));
        when(arcRepo.findAll()).thenReturn(List.of(arcEntity));
        when(nodeRepo.save(any(ArcNodeEntity.class))).thenReturn(nodeEntity);
        when(nodeRepo.findByArcIdOrderByOrdAsc("arc1")).thenReturn(List.of(nodeEntity));
        when(nodeRepo.findById("n1")).thenReturn(Optional.of(nodeEntity));
        when(clueRepo.save(any(ArcClueEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(clueRepo.findByArcId("arc1")).thenReturn(List.of(clueEntity));
        when(clueRepo.findById("cl1")).thenReturn(Optional.of(clueEntity));

        Arc savedArc = store.saveArc(Arc.builder().id("arc1").title("Arc").build());
        assertEquals("Arc", savedArc.getTitle());
        assertEquals("v", savedArc.getData().get("k"));
        assertTrue(store.findArcById(" ").isEmpty());
        assertTrue(store.findArcById("arc1").isPresent());
        assertEquals(1, store.findAllArcs().size());

        ArcNode savedNode = store.saveNode(ArcNode.builder().id("n1").arcId("arc1").ord(1).build());
        assertEquals("arc1", savedNode.getArcId());
        assertTrue(store.findNodeById(" ").isEmpty());
        assertTrue(store.findNodeById("n1").isPresent());
        assertEquals(1, store.findNodesByArcIdOrderByOrdAsc("arc1").size());
        assertTrue(store.findNodesByArcIdOrderByOrdAsc(" ").isEmpty());

        ArcClue savedClue = store.saveClue(ArcClue.builder().id("cl1").arcId("arc1").content("c").build());
        assertEquals("c", savedClue.getContent());
        assertTrue(store.findClueById(" ").isEmpty());
        assertTrue(store.findClueById("cl1").isPresent());
        assertEquals(1, store.findCluesByArcId("arc1").size());
        assertTrue(store.findCluesByArcId(" ").isEmpty());

        store.deleteArc(savedArc);
        store.deleteNode(savedNode);
        store.deleteClue(savedClue);
        verify(arcRepo).delete(arcEntity);
        verify(nodeRepo).delete(nodeEntity);
        verify(clueRepo).delete(clueEntity);
    }
}
