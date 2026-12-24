package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.arc.Arc;
import com.wanxiang.engine.domain.arc.ArcClue;
import com.wanxiang.engine.domain.shared.ArcKind;
import com.wanxiang.engine.domain.actor.Attitude;
import com.wanxiang.engine.domain.actor.Belief;
import com.wanxiang.engine.domain.shared.BeliefLayer;
import com.wanxiang.engine.domain.shared.Control;
import com.wanxiang.engine.domain.event.Event;
import com.wanxiang.engine.domain.event.EventActor;
import com.wanxiang.engine.domain.shared.EventRole;
import com.wanxiang.engine.domain.event.Memory;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.domain.shared.Scope;
import com.wanxiang.engine.domain.thread.ThreadItem;
import com.wanxiang.engine.domain.shared.TruthValue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class TurnSnapshotCodecTest {

    private final ObjectMapper om = new ObjectMapper().findAndRegisterModules();
    private final TurnSnapshotCodec codec = new TurnSnapshotCodec(om, new com.wanxiang.engine.service.store.LocalFileStore());

    @Test
    @SuppressWarnings("unchecked")
    void v3RoundTripUsesExplicitDtosWithoutJpaVersionField(@TempDir Path dir) throws Exception {
        Instant updatedAt = Instant.parse("2026-12-24T01:02:03Z");
        SaveState state = SaveState.builder().slot("slot1").day(2).hour(9).minute(30)
                .locationId("r_home").playerId("c_hero").chapter("ch1")
                .data(new LinkedHashMap<>(Map.of("turnNo", 3, "activeArc", "a_main",
                        "nested", new LinkedHashMap<>(Map.of("flag", true)))))
                .updatedAt(updatedAt).version(7L).build();
        Actor actor = Actor.builder().id("c_hero").kind(ActorKind.INDIVIDUAL).name("Hero")
                .control(Control.PLAYER).templates(new ArrayList<>(List.of("t_default")))
                .data(new LinkedHashMap<>(Map.of("publicName", "Hero", "secretInfo", Map.of("trueName", "Hero"))))
                .version(4L).build();
        Event event = Event.builder().id("e_1").day(2).hour(9).minute(30).regionId("r_home")
                .placeId("r_home").summary("Something happened").importance(0.8).scope(Scope.LOCAL)
                .turnNo(3).raw("{\"k\":1}").build();
        EventActor eventActor = EventActor.builder().eventId("e_1").actorId("c_hero").role(EventRole.ACTOR).build();
        Memory memory = Memory.builder().id("m_1").actorId("c_hero").eventId("e_1").note("remembered")
                .emotion("calm").salience(0.6).day(2).hour(9).minute(30).important(true)
                .subjectIds(",c_hero,").kind("event").keywords("key").turnNo(3).build();
        Attitude attitude = Attitude.builder().id("at_1").observerId("c_hero").targetId("c_npc")
                .deed("helped").sentiment(0.5).confidence(1.0).source("witness").eventId("e_1").day(2).build();
        Belief belief = Belief.builder().id("b_1").holderId("c_hero").text("A belief")
                .layer(BeliefLayer.CURRENT).certainty(0.8).truthValue(TruthValue.TRUE)
                .source("witness").falsifiable(false).factId("f_1").build();
        Arc arc = Arc.builder().id("a_main").kind(ArcKind.MAIN).title("Main").cause("Cause").truth("Truth")
                .windowFromHour(0).windowToHour(48).status("ACTIVE")
                .data(new LinkedHashMap<>(Map.of("endings", List.of(Map.of("id", "e1"))))).build();
        ArcClue clue = ArcClue.builder().id("cl_1").arcId("a_main").nodeId("n_1")
                .content("Clue text").unlocked(true).build();
        ThreadItem thread = ThreadItem.builder().id("th_1").text("Follow up").expires("later").status("open").build();

        SnapshotTableData data = new SnapshotTableData(List.of(state), List.of(actor), List.of(event),
                List.of(eventActor), List.of(memory), List.of(attitude), List.of(belief), List.of(arc),
                List.of(clue), List.of(thread));
        codec.write(dir, data);

        for (String file : List.of("save_state.json", "actors.json", "events.json", "event_actors.json",
                "memories.json", "attitudes.json", "beliefs.json", "arcs.json", "arc_clues.json", "threads.json")) {
            assertTrue(Files.exists(dir.resolve(file)), "missing snapshot file: " + file);
        }
        JsonNode rawState = om.readTree(dir.resolve("save_state.json").toFile()).get(0);
        JsonNode rawActor = om.readTree(dir.resolve("actors.json").toFile()).get(0);
        JsonNode rawArc = om.readTree(dir.resolve("arcs.json").toFile()).get(0);
        JsonNode rawClue = om.readTree(dir.resolve("arc_clues.json").toFile()).get(0);
        assertFalse(rawState.has("version"), "v3 DTO 不应序列化 JPA 乐观锁字段");
        assertFalse(rawActor.has("version"), "v3 DTO 不应序列化 JPA 乐观锁字段");
        assertEquals(Set.of("id", "status"), fieldNames(rawArc), "v3 支线快照只保留运行时状态");
        assertFalse(rawClue.has("content"), "v3 线索快照不保存可重建的正文");

        SnapshotTableData restored = codec.read(dir, 3);
        SaveState rs = restored.saveStates().get(0);
        assertEquals("slot1", rs.getSlot());
        assertEquals(2, rs.getDay());
        assertEquals(9, rs.getHour());
        assertEquals(30, rs.getMinute());
        assertEquals("r_home", rs.getLocationId());
        assertEquals("c_hero", rs.getPlayerId());
        assertEquals(updatedAt, rs.getUpdatedAt());
        assertNull(rs.getVersion());
        assertEquals(3, ((Number) rs.getData().get("turnNo")).intValue());
        assertEquals("a_main", rs.getData().get("activeArc"));
        assertTrue(((Map<String, Object>) rs.getData().get("nested")).get("flag") instanceof Boolean b && b);

        Actor ra = restored.actors().get(0);
        assertEquals("c_hero", ra.getId());
        assertEquals(ActorKind.INDIVIDUAL, ra.getKind());
        assertEquals(Control.PLAYER, ra.getControl());
        assertEquals(List.of("t_default"), ra.getTemplates());
        assertEquals("Hero", ra.getData().get("publicName"));
        assertNull(ra.getVersion());

        Event re = restored.events().get(0);
        assertEquals("e_1", re.getId());
        assertEquals(Scope.LOCAL, re.getScope());
        assertEquals(3, re.getTurnNo());
        assertEquals("{\"k\":1}", re.getRaw());
        assertEquals(EventRole.ACTOR, restored.eventActors().get(0).getRole());

        Memory rm = restored.memories().get(0);
        assertEquals("remembered", rm.getNote());
        assertEquals(0.6, rm.getSalience());
        assertTrue(rm.isImportant());
        assertEquals(",c_hero,", rm.getSubjectIds());
        Attitude rat = restored.attitudes().get(0);
        assertEquals(0.5, rat.getSentiment());
        assertEquals("witness", rat.getSource());
        Belief rb = restored.beliefs().get(0);
        assertEquals(BeliefLayer.CURRENT, rb.getLayer());
        assertEquals(TruthValue.TRUE, rb.getTruthValue());
        assertFalse(rb.isFalsifiable());
        assertEquals("f_1", rb.getFactId());
        Arc rarc = restored.arcs().get(0);
        assertEquals("a_main", rarc.getId());
        assertEquals("ACTIVE", rarc.getStatus());
        assertEquals("", rarc.getTitle(), "静态支线字段由恢复后的静态同步重建");
        assertTrue(rarc.getData().isEmpty());
        ArcClue rc = restored.arcClues().get(0);
        assertTrue(rc.isUnlocked());
        assertEquals("n_1", rc.getNodeId());
        assertEquals("a_main", rc.getArcId());
        assertNull(rc.getContent(), "静态线索正文由恢复后的静态同步重建");
        ThreadItem rt = restored.threads().get(0);
        assertEquals("Follow up", rt.getText());
        assertEquals("open", rt.getStatus());
    }

    @Test
    void readNormalizesSaveStateSchemaAndRejectsFutureStateVersion(@TempDir Path dir) throws Exception {
        SaveState legacy = SaveState.builder().slot("slot1").day(1).hour(8).minute(0)
                .locationId("r_home").playerId("c_hero").chapter("ch1")
                .data(new LinkedHashMap<>(Map.of("turnNo", "5", "nodeOrd", "1"))).build();
        codec.write(dir, new SnapshotTableData(List.of(legacy), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(), List.of()));
        SaveState restored = codec.read(dir, 3).saveStates().get(0);
        assertEquals(5, restored.getData().get("turnNo"));
        assertEquals(1, restored.getData().get("nodeOrd"));
        assertEquals(com.wanxiang.engine.service.state.SaveStateSchema.CURRENT_VERSION, restored.getData().get("stateVersion"));

        // 状态 schema 版本高于当前支持版本时必须拒绝恢复
        JsonNode root = om.readTree(dir.resolve("save_state.json").toFile());
        ((com.fasterxml.jackson.databind.node.ObjectNode) root.get(0).get("data"))
                .put("stateVersion", com.wanxiang.engine.service.state.SaveStateSchema.CURRENT_VERSION + 1);
        om.writeValue(dir.resolve("save_state.json").toFile(), root);
        assertThrows(IllegalArgumentException.class, () -> codec.read(dir, 3));
    }

    @Test
    void v3DropsRebuildableStaticActorDataButKeepsRuntimeAndPlayerData(@TempDir Path dir) throws Exception {
        Map<String, Object> npcData = new LinkedHashMap<>();
        npcData.put("publicInfo", Map.of("publicName", "NPC"));
        npcData.put("secretInfo", Map.of("trueName", "Hidden NPC"));
        npcData.put("publicName", "NPC");
        npcData.put("role", "clerk");
        npcData.put("stats", Map.of("str", 5));
        npcData.put("items", List.of(Map.of("name", "key")));
        npcData.put("relations", List.of(Map.of("subject", "c_hero", "topic", "attitude")));
        npcData.put("impressions", Map.of("impressions", Map.of("c_hero", Map.of("attitude", "trusted"))));
        npcData.put("initialRelations", List.of());
        Actor fixedNpc = Actor.builder().id("c_npc").kind(ActorKind.INDIVIDUAL).name("NPC")
                .control(Control.AI).templates(new ArrayList<>()).data(npcData).build();
        Map<String, Object> transientData = new LinkedHashMap<>(Map.of(
                "transient", true, "publicName", "Passerby", "role", "witness",
                "relations", List.of(), "lastSeenTurn", 2));
        Actor transientNpc = Actor.builder().id("c_temp").kind(ActorKind.INDIVIDUAL).name("Passerby")
                .control(Control.AI).templates(new ArrayList<>()).data(transientData).build();
        Map<String, Object> playerData = new LinkedHashMap<>(Map.of(
                "publicName", "Hero", "publicInfo", Map.of("publicName", "Hero"),
                "relations", List.of(), "impressions", Map.of()));
        Actor player = Actor.builder().id("c_hero").kind(ActorKind.INDIVIDUAL).name("Hero")
                .control(Control.PLAYER).templates(new ArrayList<>()).data(playerData).build();
        Actor region = Actor.builder().id("r_home").kind(ActorKind.REGION).name("Home")
                .templates(new ArrayList<>()).data(new LinkedHashMap<>(Map.of(
                "commonKnowledge", List.of("Known fact"), "parentId", "r_parent"))).build();

        codec.write(dir, new SnapshotTableData(List.of(), List.of(fixedNpc, transientNpc, player, region),
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of()));
        SnapshotTableData restored = codec.read(dir, 3);
        Map<String, Actor> byId = new LinkedHashMap<>();
        for (Actor a : restored.actors()) byId.put(a.getId(), a);

        Map<String, Object> npcAfter = byId.get("c_npc").getData();
        assertFalse(npcAfter.containsKey("publicInfo"));
        assertFalse(npcAfter.containsKey("secretInfo"));
        assertFalse(npcAfter.containsKey("publicName"));
        assertFalse(npcAfter.containsKey("role"));
        assertFalse(npcAfter.containsKey("stats"));
        assertFalse(npcAfter.containsKey("items"));
        assertTrue(npcAfter.containsKey("relations"));
        assertTrue(npcAfter.containsKey("impressions"));
        assertTrue(npcAfter.containsKey("initialRelations"));

        Map<String, Object> transientAfter = byId.get("c_temp").getData();
        assertEquals(Boolean.TRUE, transientAfter.get("transient"));
        assertEquals("Passerby", transientAfter.get("publicName"));
        assertEquals("witness", transientAfter.get("role"));
        assertEquals(2, ((Number) transientAfter.get("lastSeenTurn")).intValue());

        Map<String, Object> playerAfter = byId.get("c_hero").getData();
        assertEquals("Hero", playerAfter.get("publicName"));
        assertNotNull(playerAfter.get("publicInfo"));

        assertTrue(byId.get("r_home").getData().isEmpty(), "地区静态 data 应由世界文件重建");
    }

    @Test
    void v2LegacyEntityJsonStillReadsAndNormalizesMemories(@TempDir Path dir) throws Exception {
        SaveState legacyState = SaveState.builder().slot("slot1").day(1).hour(8).minute(0)
                .locationId("r_home").playerId("c_hero").chapter("ch1")
                .data(new LinkedHashMap<>(Map.of("turnNo", 1))).build();
        Memory legacyMemory = Memory.builder().id("m_legacy").actorId("c_hero").eventId("e_1")
                .note("legacy").subjectIds(null).kind(null).keywords(null).build();
        Actor legacyActor = Actor.builder().id("c_hero").kind(ActorKind.INDIVIDUAL).name("Hero")
                .control(Control.PLAYER).templates(new ArrayList<>()).data(new LinkedHashMap<>()).version(2L).build();
        Event legacyEvent = Event.builder().id("e_legacy").day(1).hour(8).minute(0)
                .summary("Legacy event").scope(Scope.LOCAL).build();
        EventActor legacyEventActor = EventActor.builder().eventId("e_legacy").actorId("c_hero")
                .role(EventRole.WITNESS).build();
        Attitude legacyAttitude = Attitude.builder().id("at_legacy").observerId("c_hero")
                .targetId("c_npc").deed("met").sentiment(0.1).confidence(1.0).day(1).build();
        Belief legacyBelief = Belief.builder().id("b_legacy").holderId("c_hero").text("old belief")
                .layer(BeliefLayer.CURRENT).certainty(0.7).truthValue(TruthValue.UNKNOWN).build();
        Arc legacyArc = Arc.builder().id("a_legacy").kind(ArcKind.MAIN).title("Legacy arc")
                .cause("cause").truth("truth").status("ACTIVE").data(new LinkedHashMap<>()).build();
        ArcClue legacyClue = ArcClue.builder().id("cl_legacy").arcId("a_legacy").nodeId("n_1")
                .content("clue").unlocked(false).build();
        ThreadItem legacyThread = ThreadItem.builder().id("th_legacy").text("thread").status("open").build();

        om.writeValue(dir.resolve("save_state.json").toFile(), List.of(legacyState));
        om.writeValue(dir.resolve("actors.json").toFile(), List.of(legacyActor));
        om.writeValue(dir.resolve("events.json").toFile(), List.of(legacyEvent));
        om.writeValue(dir.resolve("event_actors.json").toFile(), List.of(legacyEventActor));
        om.writeValue(dir.resolve("memories.json").toFile(), List.of(legacyMemory));
        om.writeValue(dir.resolve("attitudes.json").toFile(), List.of(legacyAttitude));
        om.writeValue(dir.resolve("beliefs.json").toFile(), List.of(legacyBelief));
        om.writeValue(dir.resolve("arcs.json").toFile(), List.of(legacyArc));
        om.writeValue(dir.resolve("arc_clues.json").toFile(), List.of(legacyClue));
        om.writeValue(dir.resolve("threads.json").toFile(), List.of(legacyThread));

        SnapshotTableData restored = codec.read(dir, 2);
        assertEquals(1, restored.saveStates().size());
        assertEquals("slot1", restored.saveStates().get(0).getSlot());
        Memory migrated = restored.memories().get(0);
        assertEquals("", migrated.getSubjectIds());
        assertEquals("event", migrated.getKind());
        assertEquals("", migrated.getKeywords());
        assertEquals("c_hero", restored.actors().get(0).getId());
        assertEquals("e_legacy", restored.events().get(0).getId());
        assertEquals(EventRole.WITNESS, restored.eventActors().get(0).getRole());
        assertEquals("at_legacy", restored.attitudes().get(0).getId());
        assertEquals("b_legacy", restored.beliefs().get(0).getId());
        assertEquals("a_legacy", restored.arcs().get(0).getId());
        assertEquals("Legacy arc", restored.arcs().get(0).getTitle(), "旧快照仍按完整实体格式读取");
        assertEquals("cl_legacy", restored.arcClues().get(0).getId());
        assertEquals("clue", restored.arcClues().get(0).getContent());
        assertEquals("th_legacy", restored.threads().get(0).getId());
    }

    private static Set<String> fieldNames(JsonNode node) {
        java.util.Set<String> names = new java.util.LinkedHashSet<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }
}
