package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.entity.ActorKind;
import com.wanxiang.engine.entity.Control;
import com.wanxiang.engine.entity.Event;
import com.wanxiang.engine.entity.EventActor;
import com.wanxiang.engine.entity.EventRole;
import com.wanxiang.engine.entity.Memory;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.repo.EventActorRepo;
import com.wanxiang.engine.repo.EventRepo;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.repo.MemoryRepo;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.DefaultActorReader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GameToolServiceTest {

    private final ObjectMapper om = new ObjectMapper();
    private EventRepo eventRepo;
    private EventActorRepo eventActorStore;
    private MemoryRepo memoryRepo;
    private ActorReader actorReader;
    private GameToolService service;
    private SaveState st;
    private Actor hero;

    @BeforeEach
    void setUp() {
        hero = Actor.builder().id("c_hero").name("沈砚").kind(ActorKind.INDIVIDUAL).control(Control.PLAYER).data(new HashMap<>()).build();
        eventRepo = mock(EventRepo.class);
        eventActorStore = mock(EventActorRepo.class);
        memoryRepo = mock(MemoryRepo.class);
        Actor npc = Actor.builder().id("c_6m3x9q2t").name("周铎").kind(ActorKind.INDIVIDUAL).control(Control.AI).data(new HashMap<>()).build();
        ActorStore actorRepo = mock(ActorStore.class);
        when(actorRepo.findById("c_hero")).thenReturn(Optional.of(hero));
        when(actorRepo.findByName("沈砚")).thenReturn(Optional.of(hero));
        when(actorRepo.findById("c_6m3x9q2t")).thenReturn(Optional.of(npc));
        when(actorRepo.findByName("周铎")).thenReturn(Optional.of(npc));
        actorReader = new DefaultActorReader(actorRepo);
        when(eventRepo.findAllByOrderByDayDescHourDescMinuteDesc()).thenReturn(List.of(
                Event.builder().id("e2").day(1).hour(9).minute(5).summary("火车站发现时间残留").importance(0.5).build(),
                Event.builder().id("e1").day(1).hour(8).minute(10).summary("报摊扫描").importance(0.5).build()));
        when(eventActorStore.findByActorId("c_hero")).thenReturn(List.of(EventActor.builder().eventId("e1").actorId("c_hero").role(EventRole.ACTOR).build()));
        when(memoryRepo.findByActorIdOrderBySalienceDesc("c_6m3x9q2t")).thenReturn(List.of(
                Memory.builder().id("m1").actorId("c_6m3x9q2t").day(1).hour(8).minute(30).salience(0.8).emotion("警惕")
                        .note("红围巾女人问过支线车次").subjectIds(",c_hero,").keywords("红围巾,车次").build(),
                Memory.builder().id("m2").actorId("c_6m3x9q2t").day(1).hour(8).minute(10).salience(0.5).emotion("专注")
                        .note("收到扫描读数").subjectIds(",c_other,").build()));
        Map<String, Object> data = new LinkedHashMap<>();
        Map<String, Object> props = new LinkedHashMap<>();
        Map<String, Object> p1 = new LinkedHashMap<>();
        p1.put("id", "prop_1"); p1.put("from", "红围巾女人"); p1.put("fromId", "c_9x4r2tb7");
        p1.put("to", "沈砚"); p1.put("toId", "c_hero"); p1.put("topic", "换个地方谈");
        p1.put("suggestedGoal", "离开街面再谈"); p1.put("status", "pending"); p1.put("updatedTurn", 2);
        Map<String, Object> p2 = new LinkedHashMap<>();
        p2.put("id", "prop_2"); p2.put("from", "沈砚"); p2.put("fromId", "c_hero");
        p2.put("to", "周铎"); p2.put("toId", "c_6m3x9q2t"); p2.put("topic", "问话节奏");
        p2.put("status", "accepted"); p2.put("reason", "同意先问话"); p2.put("updatedTurn", 1);
        props.put("prop_1", p1); props.put("prop_2", p2);
        data.put("pendingProposals", props);
        st = SaveState.builder().slot("slot1").day(1).hour(9).minute(0).playerId("c_hero").data(data).build();
        service = new GameToolService(eventRepo, eventActorStore, memoryRepo, actorReader);
    }

    @Test
    void searchesEventsByQueryAndActor() {
        ObjectNode args = om.createObjectNode().put("query", "时间残留").put("limit", 3);
        String out = service.execute(st, "search_events", args);
        assertTrue(out.contains("e2"));
        assertTrue(out.contains("火车站发现时间残留"));
        assertFalse(out.contains("[e1]"));

        ObjectNode actorArgs = om.createObjectNode().put("actor", "沈砚");
        String byActor = service.execute(st, "search_events", actorArgs);
        assertTrue(byActor.contains("e1"));
        assertFalse(byActor.contains("e2"));
    }

    @Test
    void searchesActorMemoriesAndProposals() {
        ObjectNode memArgs = om.createObjectNode().put("actor", "周铎").put("query", "红围巾").put("limit", 2);
        String mem = service.execute(st, "search_memories", memArgs);
        assertTrue(mem.contains("红围巾女人问过支线车次"));
        assertFalse(mem.contains("收到扫描读数"));

        ObjectNode subjectArgs = om.createObjectNode().put("actor", "周铎").put("subject", "沈砚").put("limit", 5);
        String bySubject = service.execute(st, "search_memories", subjectArgs);
        assertTrue(bySubject.contains("红围巾女人问过支线车次"), "按 subject 过滤应返回与目标角色相关的记忆");
        assertFalse(bySubject.contains("收到扫描读数"));

        ObjectNode propArgs = om.createObjectNode().put("actor", "沈砚").put("status", "pending");
        String props = service.execute(st, "search_proposals", propArgs);
        assertTrue(props.contains("prop_1"));
        assertTrue(props.contains("换个地方谈"));
        assertFalse(props.contains("prop_2"));
    }

    @Test
    void rejectsUnknownToolAndMissingArgs() {
        assertTrue(service.execute(st, "drop_database", om.createObjectNode()).contains("未知工具"));
        assertTrue(service.execute(st, "search_events", om.createObjectNode()).contains("缺少"));
        assertTrue(service.execute(st, "search_memories", om.createObjectNode()).contains("缺少"));
        assertTrue(service.execute(st, "search_proposals", om.createObjectNode().put("status", "pending")).contains("prop_1"));
    }
}
