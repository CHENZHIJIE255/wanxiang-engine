package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.ActorEntity;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.shared.Control;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ActorMapperTest {

    private final ActorMapper mapper = new ActorMapper();

    @Test
    void mapsFieldsAndDeepCopiesTemplatesAndData() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("tags", new ArrayList<>(List.of("a")));
        ActorEntity entity = ActorEntity.builder()
                .id("c_hero").kind(ActorKind.INDIVIDUAL).control(Control.PLAYER).name("Hero")
                .templates(new ArrayList<>(List.of("tpl"))).data(data).version(3L).build();

        Actor actor = mapper.toDomain(entity);
        assertEquals("c_hero", actor.getId());
        assertEquals(ActorKind.INDIVIDUAL, actor.getKind());
        assertEquals(Control.PLAYER, actor.getControl());
        assertEquals(3L, actor.getVersion());
        assertEquals(List.of("tpl"), actor.getTemplates());
        assertEquals(List.of("a"), actor.getData().get("tags"));

        actor.getTemplates().add("x");
        ((List<String>) actor.getData().get("tags")).add("b");
        assertEquals(List.of("tpl"), entity.getTemplates());
        assertEquals(List.of("a"), entity.getData().get("tags"));
        assertNotSame(actor.getTemplates(), entity.getTemplates());
    }

    @Test
    void copyIntoPreservesTargetVersion() {
        ActorEntity target = ActorEntity.builder().id("c_hero").kind(ActorKind.INDIVIDUAL).name("old")
                .templates(new ArrayList<>()).data(new LinkedHashMap<>()).version(4L).build();
        Actor source = Actor.builder().id("c_hero").kind(ActorKind.INDIVIDUAL).control(Control.AI).name("new")
                .templates(new ArrayList<>(List.of("tpl"))).data(new LinkedHashMap<>(Map.of("role", "clerk")))
                .version(2L).build();

        mapper.copyInto(source, target);
        assertEquals(4L, target.getVersion());
        assertEquals("new", target.getName());
        assertEquals(Control.AI, target.getControl());
        assertEquals(List.of("tpl"), target.getTemplates());
        assertEquals("clerk", target.getData().get("role"));
    }
}
