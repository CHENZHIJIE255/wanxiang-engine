package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.SaveStateEntity;
import com.wanxiang.engine.domain.state.SaveState;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SaveStateMapperTest {

    private final SaveStateMapper mapper = new SaveStateMapper();

    @Test
    void mapsFieldsAndDeepCopiesMutableData() {
        Instant now = Instant.parse("2026-12-24T01:02:03Z");
        Map<String, Object> nested = new LinkedHashMap<>();
        nested.put("list", new ArrayList<>(List.of("a", "b")));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("nested", nested);
        SaveStateEntity entity = SaveStateEntity.builder()
                .slot("slot1").day(2).hour(3).minute(4)
                .locationId("r_home").playerId("c_hero").chapter("ch1")
                .data(data).version(5L).updatedAt(now).build();

        SaveState domain = mapper.toDomain(entity);
        assertEquals("slot1", domain.getSlot());
        assertEquals("r_home", domain.getLocationId());
        assertEquals(5L, domain.getVersion());
        assertEquals(now, domain.getUpdatedAt());

        nested.put("extra", "changed");
        ((List<String>) ((Map<?, ?>) domain.getData().get("nested")).get("list")).add("domain-only");
        assertFalse(((Map<?, ?>) domain.getData().get("nested")).containsKey("extra"));
        assertEquals(List.of("a", "b"), ((Map<?, ?>) entity.getData().get("nested")).get("list"));

        SaveStateEntity back = mapper.toEntity(domain);
        assertEquals("slot1", back.getSlot());
        assertEquals(5L, back.getVersion());
        assertFalse(((Map<?, ?>) back.getData().get("nested")).containsKey("extra"));
        assertNotSame(domain.getData(), back.getData());
    }

    @Test
    void copyIntoPreservesTargetVersionAndCopiesData() {
        SaveStateEntity target = SaveStateEntity.builder().slot("slot1").version(7L).data(new LinkedHashMap<>()).build();
        SaveState source = SaveState.builder().slot("slot1").day(9).hour(8).minute(7)
                .locationId("r_new").playerId("c_new").chapter("ch2")
                .data(new LinkedHashMap<>(Map.of("k", "v"))).version(6L).build();

        mapper.copyInto(source, target);
        assertEquals(7L, target.getVersion());
        assertEquals(9, target.getDay());
        assertEquals("r_new", target.getLocationId());
        assertEquals("v", target.getData().get("k"));
        assertNotSame(source.getData(), target.getData());
    }
}
