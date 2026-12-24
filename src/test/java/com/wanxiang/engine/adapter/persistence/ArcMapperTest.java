package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.ArcClueEntity;
import com.wanxiang.engine.adapter.persistence.entity.ArcEntity;
import com.wanxiang.engine.adapter.persistence.entity.ArcNodeEntity;
import com.wanxiang.engine.domain.arc.Arc;
import com.wanxiang.engine.domain.arc.ArcClue;
import com.wanxiang.engine.domain.arc.ArcNode;
import com.wanxiang.engine.domain.shared.ArcKind;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ArcMapperTest {

    private final ArcMapper arcMapper = new ArcMapper();
    private final ArcNodeMapper nodeMapper = new ArcNodeMapper();
    private final ArcClueMapper clueMapper = new ArcClueMapper();

    @Test
    void mapsArcWithDeepCopiedData() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("endings", new ArrayList<>(List.of(Map.of("id", "end_a"))));
        ArcEntity entity = ArcEntity.builder().id("arc1").kind(ArcKind.MAIN).title("Arc")
                .cause("cause").truth("truth").windowFromHour(1).windowToHour(24)
                .status("ACTIVE").data(data).build();
        Arc domain = arcMapper.toDomain(entity);
        assertEquals("arc1", domain.getId());
        assertEquals(ArcKind.MAIN, domain.getKind());
        assertEquals(24, domain.getWindowToHour());
        assertEquals("end_a", ((Map<?, ?>) ((List<?>) domain.getData().get("endings")).get(0)).get("id"));
        domain.getData().put("extra", "x");
        ((List<?>) domain.getData().get("endings")).clear();
        assertEquals(1, ((List<?>) entity.getData().get("endings")).size());
        assertFalse(entity.getData().containsKey("extra"));

        ArcEntity back = arcMapper.toEntity(domain);
        assertEquals("cause", back.getCause());
        assertNotSame(domain.getData(), back.getData());
        assertNull(arcMapper.toDomain(null));
        assertNull(arcMapper.toEntity(null));
    }

    @Test
    void mapsArcNodeAndClue() {
        Map<String, Object> trigger = new LinkedHashMap<>(Map.of("flag", "f1"));
        ArcNodeEntity nodeEntity = ArcNodeEntity.builder().id("n1").arcId("arc1").ord(2)
                .trigger(trigger).scene("scene").raw("[]").build();
        ArcNode node = nodeMapper.toDomain(nodeEntity);
        assertEquals("arc1", node.getArcId());
        assertEquals(2, node.getOrd());
        assertEquals("f1", node.getTrigger().get("flag"));
        trigger.put("flag", "changed");
        assertEquals("f1", node.getTrigger().get("flag"));
        ArcNodeEntity nodeBack = nodeMapper.toEntity(node);
        assertEquals("scene", nodeBack.getScene());
        assertNotSame(node.getTrigger(), nodeBack.getTrigger());

        ArcClueEntity clueEntity = ArcClueEntity.builder().id("cl1").arcId("arc1").nodeId("n1")
                .content("clue").unlocked(true).build();
        ArcClue clue = clueMapper.toDomain(clueEntity);
        assertEquals("clue", clue.getContent());
        assertTrue(clue.isUnlocked());
        assertEquals("n1", clueMapper.toEntity(clue).getNodeId());
        assertNull(clueMapper.toDomain(null));
        assertNull(clueMapper.toEntity(null));
        assertNull(nodeMapper.toDomain(null));
        assertNull(nodeMapper.toEntity(null));
    }
}
