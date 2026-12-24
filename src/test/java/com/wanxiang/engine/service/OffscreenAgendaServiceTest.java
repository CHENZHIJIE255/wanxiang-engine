package com.wanxiang.engine.service;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.entity.ActorKind;
import com.wanxiang.engine.entity.Control;
import com.wanxiang.engine.entity.Event;
import com.wanxiang.engine.entity.EventActor;
import com.wanxiang.engine.entity.Memory;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.repo.EventActorRepo;
import com.wanxiang.engine.repo.EventRepo;
import com.wanxiang.engine.repo.MemoryRepo;
import com.wanxiang.engine.service.read.DefaultActorReader;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class OffscreenAgendaServiceTest {

    private Actor actor(String id, String name, String... steps) {
        Map<String, Object> agenda = new LinkedHashMap<>();
        agenda.put("title", "Personal mainline");
        agenda.put("hoursPerStep", 1.0);
        agenda.put("steps", List.of(steps));
        Map<String, Object> data = new HashMap<>();
        data.put("agenda", agenda);
        return Actor.builder().id(id).name(name).kind(ActorKind.INDIVIDUAL).control(Control.AI)
                .templates(new ArrayList<>()).data(data).build();
    }

    private SaveState save() {
        Map<String, Object> data = new HashMap<>();
        data.put("turnNo", 0);
        data.put("npcStatus", new LinkedHashMap<String, Object>());
        return SaveState.builder().slot("test").day(1).hour(8).minute(0)
                .locationId("loc_test").playerId("p_hero").data(data).build();
    }

    private OffscreenAgendaService service(List<Actor> actors) {
        ActorStore actorRepo = mock(ActorStore.class);
        when(actorRepo.findByKind(ActorKind.INDIVIDUAL)).thenReturn(actors);
        when(actorRepo.findById(anyString())).thenAnswer(inv -> actors.stream()
                .filter(a -> a.getId().equals(inv.getArgument(0))).findFirst());
        return new OffscreenAgendaService(new DefaultActorReader(actorRepo), mock(EventRepo.class),
                mock(EventActorRepo.class), mock(MemoryRepo.class), new IdGen());
    }

    @Test
    @SuppressWarnings("unchecked")
    void offscreenAgendaAdvancesWithElapsedTimeAndCreatesHiddenEvents() {
        Actor a = actor("c_agenda", "AgendaActor", "first step", "second step");
        ActorStore actorRepo = mock(ActorStore.class);
        when(actorRepo.findByKind(ActorKind.INDIVIDUAL)).thenReturn(List.of(a));
        EventRepo eventRepo = mock(EventRepo.class);
        EventActorRepo eventActorStore = mock(EventActorRepo.class);
        MemoryRepo memoryRepo = mock(MemoryRepo.class);
        OffscreenAgendaService svc = new OffscreenAgendaService(new DefaultActorReader(actorRepo),
                eventRepo, eventActorStore, memoryRepo, new IdGen());
        SaveState st = save();

        // 30 分钟未到 1 小时：只累计时间
        assertEquals(0, svc.advance(st, 30, Set.of()));
        Map<String, Object> progress = (Map<String, Object>) st.getData().get("agendaProgress");
        Map<String, Object> p1 = (Map<String, Object>) progress.get("c_agenda");
        assertEquals(0, p1.get("step"));
        assertEquals(30, p1.get("minutes"));
        verifyNoInteractions(eventRepo, eventActorStore, memoryRepo);
        assertTrue(((List<?>) st.getData().get("offscreenNotices")).isEmpty());

        // 再 30 分钟：推进第一步，写入只属于该角色的幕后事件/记忆/提醒
        assertEquals(1, svc.advance(st, 30, Set.of()));
        verify(eventRepo, times(1)).save(any(Event.class));
        verify(eventActorStore, times(1)).save(any(EventActor.class));
        verify(memoryRepo, times(1)).save(any(Memory.class));
        List<String> notices = (List<String>) st.getData().get("offscreenNotices");
        assertEquals(1, notices.size());
        assertTrue(notices.get(0).contains("AgendaActor"));
        assertTrue(notices.get(0).contains("first step"));

        // 一次推进 2 小时：跑到第二步并结束
        assertEquals(1, svc.advance(st, 120, Set.of()));
        verify(eventRepo, times(2)).save(any(Event.class));
        progress = (Map<String, Object>) st.getData().get("agendaProgress");
        assertEquals(2, ((Map<String, Object>) progress.get("c_agenda")).get("step"));
        // 已走完的 agenda 不再产生事件
        assertEquals(0, svc.advance(st, 120, Set.of()));
        verify(eventRepo, times(2)).save(any(Event.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void engagedCapturedDeadFreezeButLeftStillAdvances() {
        Actor engaged = actor("c_engaged", "EngagedActor", "s1");
        Actor captured = actor("c_captured", "CapturedActor", "s1");
        Actor dead = actor("c_dead", "DeadActor", "s1");
        Actor left = actor("c_left", "LeftActor", "s1");
        SaveState st = save();
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("CapturedActor", "captured");
        status.put("DeadActor", "dead");
        status.put("LeftActor", "left");
        st.getData().put("npcStatus", status);
        OffscreenAgendaService svc = service(List.of(engaged, captured, dead, left));

        // 在场互动中的 EngagedActor 不推进；captured/dead 冻结；离场 LeftActor 照常推进
        assertEquals(1, svc.advance(st, 60, Set.of("c_engaged")));
        Map<String, Object> progress = (Map<String, Object>) st.getData().get("agendaProgress");
        assertFalse(progress.containsKey("c_engaged"), "在场/互动中的角色不推进幕后主线");
        assertFalse(progress.containsKey("c_captured"));
        assertFalse(progress.containsKey("c_dead"));
        assertEquals(1, ((Map<String, Object>) progress.get("c_left")).get("step"), "离场角色仍可在幕后推进");
        List<String> notices = (List<String>) st.getData().get("offscreenNotices");
        assertEquals(1, notices.size());
        assertTrue(notices.get(0).contains("LeftActor"));
        assertTrue(notices.stream().noneMatch(n -> n.contains("EngagedActor") || n.contains("CapturedActor") || n.contains("DeadActor")));

        // 再经过一小时：已完成的 LeftActor 不再产生事件，Engaged/Captured/Dead 仍不推进
        assertEquals(0, svc.advance(st, 60, Set.of("c_engaged")));
        assertTrue(((List<?>) st.getData().get("offscreenNotices")).size() == 1);
    }

    @Test
    @SuppressWarnings("unchecked")
    void onStageAgentCanAdvanceOwnAgendaStep() {
        Actor a = actor("c_agenda", "AgendaActor", "first step", "second step");
        OffscreenAgendaService svc = service(List.of(a));
        SaveState st = save();
        assertEquals(1, svc.advanceForActor(st, "c_agenda"));
        Map<String, Object> progress = (Map<String, Object>) st.getData().get("agendaProgress");
        assertEquals(1, ((Map<String, Object>) progress.get("c_agenda")).get("step"));
        assertEquals(1, svc.advanceForActor(st, "c_agenda"));
        assertEquals(0, svc.advanceForActor(st, "c_agenda"));
        assertEquals(0, svc.advanceForActor(st, "c_missing"));
    }
}
