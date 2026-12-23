package com.wanxiang.engine.service.read;

import com.wanxiang.engine.entity.Actor;
import com.wanxiang.engine.entity.ActorKind;
import com.wanxiang.engine.entity.Control;
import com.wanxiang.engine.repo.ActorRepo;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DefaultActorReaderTest {

    @Test
    void returnsDetachedActorViewsAndFindsByAlias() {
        ActorRepo repo = mock(ActorRepo.class);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("publicName", "Public Hero");
        data.put("aliases", new ArrayList<>(List.of("Hero", "Boss")));
        data.put("role", "investigator");
        Actor hero = Actor.builder().id("c_hero").kind(ActorKind.INDIVIDUAL).control(Control.PLAYER)
                .name("Hero").templates(new ArrayList<>()).data(data).build();
        Actor region = Actor.builder().id("r_home").kind(ActorKind.REGION).name("Home")
                .templates(new ArrayList<>()).data(new LinkedHashMap<>(Map.of("commonKnowledge", List.of("Known")))).build();
        Actor faction = Actor.builder().id("f_guild").kind(ActorKind.FACTION).name("Guild")
                .templates(new ArrayList<>()).data(new LinkedHashMap<>()).build();

        when(repo.findById("c_hero")).thenReturn(Optional.of(hero));
        when(repo.findById("Boss")).thenReturn(Optional.empty());
        when(repo.findByName("Boss")).thenReturn(Optional.empty());
        when(repo.findAll()).thenReturn(List.of(hero, region));
        when(repo.findByKind(ActorKind.INDIVIDUAL)).thenReturn(List.of(hero));
        when(repo.findByKind(ActorKind.REGION)).thenReturn(List.of(region));
        when(repo.findByKind(ActorKind.FACTION)).thenReturn(List.of(faction));

        DefaultActorReader reader = new DefaultActorReader(repo);
        ActorView view = reader.find("c_hero").orElseThrow();
        assertEquals("c_hero", view.id());
        assertEquals(ActorKind.INDIVIDUAL, view.kind());
        assertEquals(Control.PLAYER, view.control());
        assertEquals("Hero", view.name());
        assertEquals("Public Hero", view.publicName());
        assertEquals("investigator", view.role());
        assertEquals(List.of("Hero", "Boss"), view.aliases());

        ActorView byAlias = reader.find("Boss").orElseThrow();
        assertEquals("c_hero", byAlias.id(), "别名也应解析到角色，但只返回视图");

        // 视图 data 是深拷贝，不随实体后续变化；视图副本写入也不回写实体
        data.put("role", "changed");
        hero.getData().put("aliases", List.of("Changed"));
        assertEquals("investigator", view.role());
        assertEquals(List.of("Hero", "Boss"), view.aliases());

        assertTrue(view.data().addAlias("LocalOnly"));
        assertEquals(List.of("Hero", "Boss", "LocalOnly"), view.aliases());
        assertFalse(((List<?>) hero.getData().get("aliases")).contains("LocalOnly"));

        assertEquals(1, reader.allIndividuals().size());
        assertEquals(1, reader.regions().size());
        assertEquals("r_home", reader.regions().get(0).id());
        assertEquals(1, reader.factions().size());
        assertEquals("f_guild", reader.factions().get(0).id());
        assertTrue(reader.find("missing").isEmpty());
        assertTrue(reader.find(" ").isEmpty());
    }
}
