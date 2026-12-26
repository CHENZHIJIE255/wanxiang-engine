package com.wanxiang.engine.service.state;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.actor.ActorCombatProfile;
import com.wanxiang.engine.domain.shared.ActorKind;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ActorDataTest {

    @Test
    void readsDefaultsAndTypedActorFlags() {
        Actor empty = Actor.builder().id("c_1").name("Empty").kind(ActorKind.INDIVIDUAL).build();
        ActorData none = ActorData.of(empty);
        assertEquals("", none.publicName());
        assertEquals("", none.role());
        assertEquals("", none.gender());
        assertEquals("", none.age());
        assertEquals("", none.appearance());
        assertEquals("", none.regionId());
        assertEquals("", none.parentId());
        assertTrue(none.aliases().isEmpty());
        assertTrue(none.abilities().isEmpty());
        assertTrue(none.itemNames().isEmpty());
        assertTrue(none.motives().isEmpty());
        assertTrue(none.constraints().isEmpty());
        assertTrue(none.relations().isEmpty());
        assertTrue(none.impressions().isEmpty());
        assertEquals("", none.templateId());
        assertTrue(none.agenda().isEmpty());
        assertTrue(none.cardFields().isEmpty());
        assertFalse(none.known());
        assertFalse(none.transientActor());
        assertFalse(none.remote());
        assertTrue(none.publicInfo().isEmpty());

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("publicName", "Public");
        data.put("known", true);
        data.put("transient", true);
        data.put("role", "clerk");
        data.put("regionId", "r_home");
        data.put("parentId", "r_parent");
        data.put("aliases", new ArrayList<>(List.of("A", "B")));
        data.put("commonKnowledge", List.of("Known fact"));
        data.put("publicInfo", Map.of("publicName", "Public"));
        data.put("cover", Map.of("name", "Cover"));
        data.put("state", Map.of("open", true));
        data.put("gender", "female");
        data.put("age", "29");
        data.put("appearance", "Tall");
        data.put("abilities", List.of("Observation"));
        data.put("items", List.of(Map.of("name", "Notebook"), Map.of("name", "Pen")));
        data.put("motives", Map.of("current", Map.of("text", "Find the truth")));
        data.put("constraints", List.of("Never lie"));
        data.put("relations", List.of(Map.of("subject", "c_2", "attitude", "friendly")));
        data.put("impressions", Map.of("c_2", Map.of("knowsIdentity", true)));
        data.put("template", "tpl_1");
        data.put("agenda", Map.of("title", "Plan", "steps", List.of("one", "two")));
        ActorData view = ActorData.of(Actor.builder().id("c_1").name("One").kind(ActorKind.INDIVIDUAL).data(data).build());
        assertEquals("Public", view.publicName());
        assertTrue(view.known());
        assertTrue(view.transientActor());
        assertEquals("clerk", view.role());
        assertEquals("r_home", view.regionId());
        assertEquals("r_parent", view.parentId());
        assertEquals(List.of("A", "B"), view.aliases());
        assertEquals(List.of("Known fact"), view.commonKnowledge());
        assertEquals("Public", view.publicInfo().get("publicName"));
        assertEquals("Cover", view.cover().get("name"));
        assertEquals(true, view.state().get("open"));
        assertEquals("female", view.gender());
        assertEquals("29", view.age());
        assertEquals("Tall", view.appearance());
        assertEquals(List.of("Observation"), view.abilities());
        assertEquals(List.of("Notebook", "Pen"), view.itemNames());
        assertEquals("Find the truth", ((Map<?, ?>) view.motives().get("current")).get("text"));
        assertEquals(List.of("Never lie"), view.constraints());
        assertEquals("friendly", view.relations().get(0).get("attitude"));
        assertTrue(view.impressions().containsKey("c_2"));
        assertEquals("tpl_1", view.templateId());
        assertEquals("Plan", view.agenda().get("title"));
        Map<String, Object> card = view.cardFields();
        assertEquals("female", card.get("gender"));
        assertEquals(List.of(Map.of("name", "Notebook"), Map.of("name", "Pen")), card.get("items"));
        assertFalse(card.containsKey("role"), "cardFields 只暴露角色卡私有字段白名单");
    }

    @Test
    void remoteRecognizesFlagOrRemoteRoleAndCopiesCollections() {
        Actor flagged = Actor.builder().id("c_1").name("One").kind(ActorKind.INDIVIDUAL)
                .data(new LinkedHashMap<>(Map.of("remote", true))).build();
        assertTrue(ActorData.of(flagged).remote());
        Actor remoteRole = Actor.builder().id("c_2").name("Two").kind(ActorKind.INDIVIDUAL)
                .data(new LinkedHashMap<>(Map.of("role", "远程技术支援"))).build();
        assertTrue(ActorData.of(remoteRole).remote());

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("aliases", new ArrayList<>(List.of("A")));
        data.put("publicInfo", new LinkedHashMap<>(Map.of("publicName", "P")));
        data.put("abilities", new ArrayList<>(List.of("Aim")));
        data.put("items", new ArrayList<>(List.of(Map.of("name", "Map"))));
        data.put("motives", new LinkedHashMap<>(Map.of("current", Map.of("text", "T"))));
        data.put("constraints", new ArrayList<>(List.of("C")));
        data.put("relations", new ArrayList<>(List.of(new LinkedHashMap<>(Map.of("subject", "c_2")))));
        data.put("impressions", new LinkedHashMap<>(Map.of("c_2", Map.of("knowsIdentity", true))));
        Actor actor = Actor.builder().id("c_3").name("Three").kind(ActorKind.INDIVIDUAL).data(data).build();
        ActorData view = ActorData.of(actor);
        view.aliases().add("B");
        view.publicInfo().put("publicName", "Changed");
        view.abilities().add("B");
        view.itemNames().add("B");
        view.motives().put("other", "x");
        view.constraints().add("D");
        view.relations().get(0).put("subject", "changed");
        view.relations().add(Map.of("subject", "c_9"));
        view.impressions().put("c_3", Map.of());
        assertEquals(1, view.aliases().size());
        assertEquals("P", view.publicInfo().get("publicName"));
        assertEquals(List.of("Aim"), view.abilities());
        assertEquals(List.of("Map"), view.itemNames());
        assertFalse(view.motives().containsKey("other"));
        assertEquals(List.of("C"), view.constraints());
        assertEquals("c_2", view.relations().get(0).get("subject"));
        assertEquals(1, view.relations().size());
        assertFalse(view.impressions().containsKey("c_3"));
    }

    @Test
    void addAliasNormalizesDeduplicatesAndWritesBack() {
        Actor actor = Actor.builder().id("c_1").name("One").kind(ActorKind.INDIVIDUAL).build();
        ActorData view = ActorData.of(actor);
        assertTrue(view.addAlias(" Nick "));
        assertFalse(view.addAlias("Nick"));
        assertFalse(view.addAlias("   "));
        assertTrue(view.addAlias("Alias 2"));
        assertEquals(List.of("Nick", "Alias 2"), view.aliases());
        assertEquals(List.of("Nick", "Alias 2"), actor.getData().get("aliases"));

        // 读取副本仍不可修改存档
        view.aliases().add("Temp");
        assertEquals(List.of("Nick", "Alias 2"), view.aliases());
    }

    @Test
    void combatProfileDefaultsFromStatsAndPersistsLongTermState() {
        Actor actor = Actor.builder().id("c_1").name("One").kind(ActorKind.INDIVIDUAL)
                .data(new LinkedHashMap<>(Map.of("stats", Map.of("hp", 80)))).build();
        ActorData data = ActorData.of(actor);
        ActorCombatProfile initial = data.combatProfile();
        assertEquals(80, initial.currentHp());
        assertEquals(80, initial.maxHp());

        data.combatProfile(new ActorCombatProfile(30, 80, List.of("wounded")));
        assertEquals("combatProfile", actor.getData().containsKey("combatProfile") ? "combatProfile" : "");
        ActorData reloaded = ActorData.of(actor);
        assertEquals(30, reloaded.combatProfile().currentHp());
        assertEquals(80, reloaded.combatProfile().maxHp());
        assertEquals(List.of("wounded"), reloaded.combatProfile().statusIds());

        Actor noStats = Actor.builder().id("c_2").name("Two").kind(ActorKind.INDIVIDUAL).build();
        assertEquals(100, ActorData.of(noStats).combatProfile().maxHp());

        actor.getData().put("combatProfile", Map.of("maxHp", 0));
        assertEquals(80, ActorData.of(actor).combatProfile().maxHp(), "损坏 profile 回退到 stats.hp");
    }

    @Test
    @SuppressWarnings("unchecked")
    void cardFieldsAndAgendaReturnCopies() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("items", new ArrayList<>(List.of(new LinkedHashMap<>(Map.of("name", "Notebook")))));
        data.put("agenda", new LinkedHashMap<>(Map.of("steps", new ArrayList<>(List.of("one")))));
        Actor actor = Actor.builder().id("c_1").name("One").kind(ActorKind.INDIVIDUAL).data(data).build();
        ActorData view = ActorData.of(actor);

        Map<String, Object> card = view.cardFields();
        ((List<Object>) card.get("items")).clear();
        assertEquals(1, view.cardFields().get("items") instanceof List<?> l ? l.size() : -1);

        view.agenda().put("title", "Changed");
        assertFalse(view.agenda().containsKey("title"));
    }
}
