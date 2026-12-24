package com.wanxiang.engine.service.read;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.shared.Control;
import com.wanxiang.engine.service.store.ActorStore;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DefaultActorReaderTest {

    @Test
    void returnsDetachedActorViewsAndFindsByAlias() {
        ActorStore repo = mock(ActorStore.class);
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

    @Test
    void resolvesPublicInfoNamesAndUniqueShortNamesButRejectsAmbiguousShortNames() {
        ActorStore repo = mock(ActorStore.class);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("publicInfo", new LinkedHashMap<>(Map.of(
                "publicName", "披风客",
                "aliases", List.of("夜行者"))));
        Actor maier = Actor.builder().id("c_maier").kind(ActorKind.INDIVIDUAL).control(Control.AI)
                .name("赫伯特·迈尔").templates(new ArrayList<>()).data(data).build();
        Actor otherMaier = Actor.builder().id("c_other").kind(ActorKind.INDIVIDUAL).control(Control.AI)
                .name("汉斯·迈尔").templates(new ArrayList<>())
                .data(new LinkedHashMap<>()).build();
        when(repo.findAll()).thenReturn(List.of(maier, otherMaier));

        DefaultActorReader reader = new DefaultActorReader(repo);
        assertEquals("c_maier", reader.find("披风客").orElseThrow().id(), "应识别 publicInfo.publicName");
        assertEquals("c_maier", reader.find("夜行者").orElseThrow().id(), "应识别 publicInfo.aliases");
        assertEquals("c_maier", reader.find("赫伯特").orElseThrow().id(), "唯一前缀应解析到角色");
        assertTrue(reader.find("迈尔").isEmpty(), "多个简称候选时不应猜测");
    }

    @Test
    void findResolvesAcrossLookupKinds() {
        Actor maier = Actor.builder().id("c_maier").kind(ActorKind.INDIVIDUAL).control(Control.AI)
                .name("赫伯特·迈尔").templates(new ArrayList<>())
                .data(new LinkedHashMap<>(Map.of("publicInfo", new LinkedHashMap<>(Map.of(
                        "publicName", "披风客",
                        "aliases", List.of("Nightwalker"))))))
                .build();
        Actor otherMaier = Actor.builder().id("c_other").kind(ActorKind.INDIVIDUAL).control(Control.AI)
                .name("汉斯·迈尔").templates(new ArrayList<>()).data(new LinkedHashMap<>()).build();
        Actor hero = Actor.builder().id("c_hero").kind(ActorKind.INDIVIDUAL).control(Control.PLAYER)
                .name("Hero").templates(new ArrayList<>())
                .data(new LinkedHashMap<>(Map.of("publicName", "Public Hero"))).build();
        Actor region = Actor.builder().id("r_home").kind(ActorKind.REGION).name("Home")
                .templates(new ArrayList<>()).data(new LinkedHashMap<>()).build();
        Actor faction = Actor.builder().id("f_guild").kind(ActorKind.FACTION).name("Guild")
                .templates(new ArrayList<>()).data(new LinkedHashMap<>()).build();
        List<Actor> actors = List.of(maier, otherMaier, hero, region, faction);

        ActorStore repo = mock(ActorStore.class);
        when(repo.findById(anyString())).thenAnswer(inv -> actors.stream()
                .filter(a -> a.getId().equals(inv.getArgument(0))).findFirst());
        when(repo.existsById(anyString())).thenAnswer(inv -> actors.stream()
                .anyMatch(a -> a.getId().equals(inv.getArgument(0))));
        when(repo.findByName(anyString())).thenAnswer(inv -> actors.stream()
                .filter(a -> a.getName().equals(inv.getArgument(0))).findFirst());
        when(repo.findAll()).thenReturn(actors);

        DefaultActorReader reader = new DefaultActorReader(repo);
        Map<String, String> expected = new LinkedHashMap<>();
        expected.put("c_maier", "c_maier");
        expected.put("赫伯特·迈尔", "c_maier");
        expected.put("披风客", "c_maier");
        expected.put("Nightwalker", "c_maier");
        expected.put("nightwalker", "c_maier");
        expected.put("NIGHTWALKER", "c_maier");
        expected.put("赫伯特", "c_maier");
        expected.put("迈尔", null);
        expected.put("hero", "c_hero");
        expected.put("Public Hero", "c_hero");
        expected.put("Home", "r_home");
        expected.put("Hom", null);
        expected.put("Guild", "f_guild");
        expected.put("Gui", null);
        expected.put("missing", null);
        expected.put(" ", null);
        for (Map.Entry<String, String> e : expected.entrySet()) {
            assertEquals(e.getValue(), reader.find(e.getKey()).map(ActorView::id).orElse(null),
                    "lookup mismatch for: " + e.getKey());
        }
        assertTrue(reader.find(null).isEmpty());

        assertEquals("c_maier", reader.find("披风客").map(ActorView::id).orElse(null));
        assertEquals("c_maier", reader.find("nightwalker").map(ActorView::id).orElse(null));
        assertTrue(reader.find("迈尔").isEmpty(), "多候选简称不应猜测");
        assertEquals("r_home", reader.find("Home").map(ActorView::id).orElse(null));
        assertTrue(reader.find("Hom").isEmpty(), "地区不参与简称前缀匹配");
        assertTrue(reader.find("Gui").isEmpty(), "派系不参与简称前缀匹配");
    }
}
