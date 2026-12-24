package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.entity.ActorKind;
import com.wanxiang.engine.entity.Control;
import com.wanxiang.engine.entity.EventActor;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.repo.EventActorRepo;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.DefaultActorReader;
import com.wanxiang.engine.repo.EventRepo;
import com.wanxiang.engine.service.turn.TurnStateApplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ScheduledEventServiceTest {

    private final ObjectMapper om = new ObjectMapper();
    private Actor hero;
    private ActorReader actorReader;
    private EventRepo eventRepo;
    private EventActorRepo eventActorStore;
    private TurnStateApplier turnStateApplier;
    private WorldIntentService worldIntentService;
    private ScheduledEventService service;
    private SaveState st;

    @BeforeEach
    void setUp() {
        hero = Actor.builder().id("c_hero").name("沈砚").kind(ActorKind.INDIVIDUAL).control(Control.PLAYER).data(new HashMap<>()).build();
        ActorStore actorRepo = mock(ActorStore.class);
        when(actorRepo.findById(hero.getId())).thenReturn(Optional.of(hero));
        when(actorRepo.findByName(hero.getName())).thenReturn(Optional.of(hero));
        actorReader = new DefaultActorReader(actorRepo);
        eventRepo = mock(EventRepo.class);
        eventActorStore = mock(EventActorRepo.class);
        turnStateApplier = mock(TurnStateApplier.class);
        worldIntentService = mock(WorldIntentService.class);
        service = new ScheduledEventService(om, new IdGen(), eventRepo, eventActorStore, actorReader,
                turnStateApplier, worldIntentService);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("turnNo", 0);
        data.put("flags", new LinkedHashMap<String, Object>());
        st = SaveState.builder().slot("slot1").day(1).hour(8).minute(0)
                .playerId(hero.getId()).locationId("r_home").data(data).build();
    }

    @Test
    void relativeEventFiresWhenClockReachesDueTimeAndAppliesEffects() throws Exception {
        var deltas = om.readTree("""
                {"scheduled_events":[{"event":"邮差送来密信","inMinutes":30,"witnessed_by":["沈砚"],
                  "notice":"有人敲了三下门","effects":{"flags":{"got_letter":true}}}]}
                """);
        assertEquals(1, service.scheduleFromDeltas(st, deltas, 1));
        List<Map<String, Object>> rows = publicRows();
        assertEquals(1, rows.size());
        assertEquals("pending", rows.get(0).get("status"));
        assertEquals(1 * 24 * 60 + 8 * 60 + 30, rows.get(0).get("dueTotalMinutes"));
        assertEquals(1, rows.get(0).get("dueDay"));
        assertEquals(8, rows.get(0).get("dueHour"));
        assertEquals(30, rows.get(0).get("dueMinute"));

        st.setHour(8);
        st.setMinute(20);
        List<String> eventIds = new ArrayList<>();
        assertTrue(service.processDue(st, eventIds, 2).isEmpty());
        verify(eventRepo, never()).save(any());

        st.setHour(8);
        st.setMinute(30);
        List<Map<String, Object>> fired = service.processDue(st, eventIds, 2);
        assertEquals(1, fired.size());
        assertEquals("scheduled", fired.get(0).get("kind"));
        assertEquals("邮差送来密信", fired.get(0).get("event"));
        assertTrue(String.valueOf(fired.get(0).get("notice")).contains("有人敲了三下门"));
        assertEquals(1, eventIds.size());
        verify(eventRepo, times(1)).save(any());
        ArgumentCaptor<EventActor> ea = ArgumentCaptor.forClass(EventActor.class);
        verify(eventActorStore).save(ea.capture());
        assertEquals(hero.getId(), ea.getValue().getActorId());
        verify(turnStateApplier).applyFlags(eq(st), any());
        assertTrue(String.valueOf(st.getData().get("scheduledNotices")).contains("邮差送来密信"));
        assertEquals("fired", publicRows().get(0).get("status"));

        assertTrue(service.processDue(st, new ArrayList<>(), 3).isEmpty(), "已触发事件不应重复触发");
        verify(eventRepo, times(1)).save(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void staticAnchorFiresAtMinuteAndNotifiesPlayerOnlyOnce() {
        List<Map<String, Object>> anchors = new ArrayList<>();
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("id", "an_1");
        a.put("day", 1);
        a.put("hour", 16);
        a.put("minute", 30);
        a.put("event", "马车经过监狱外土路");
        a.put("missEffect", "错过押送");
        anchors.add(a);
        st.getData().put("anchors", anchors);
        st.setHour(16);
        st.setMinute(29);
        List<String> eventIds = new ArrayList<>();
        assertTrue(service.processDue(st, eventIds, 1).isEmpty());

        st.setHour(16);
        st.setMinute(30);
        List<Map<String, Object>> fired = service.processDue(st, eventIds, 2);
        assertEquals(1, fired.size());
        assertEquals("anchor", fired.get(0).get("kind"));
        assertTrue(String.valueOf(fired.get(0).get("notice")).contains("时间锚点触发：马车经过监狱外土路（错过押送）"));
        assertEquals(1, eventIds.size());
        assertTrue(String.valueOf(st.getData().get("anchorNotices")).contains("马车经过监狱外土路"));
        verify(eventActorStore, times(1)).save(any());

        assertTrue(service.processDue(st, new ArrayList<>(), 3).isEmpty());
        verify(eventRepo, times(1)).save(any());
    }

    @Test
    void hiddenScheduledEventAppliesEffectsButIsNotPushedToPlayer() throws Exception {
        var deltas = om.readTree("""
                {"scheduled_events":[{"event":"敌人在暗处换岗","inMinutes":10,"visible":false,
                  "effects":{"flags":{"guard_changed":true}}}]}
                """);
        assertEquals(1, service.scheduleFromDeltas(st, deltas, 1));
        st.setHour(8);
        st.setMinute(10);
        List<String> eventIds = new ArrayList<>();
        List<Map<String, Object>> fired = service.processDue(st, eventIds, 2);
        assertTrue(fired.isEmpty(), "visible=false 的暗处事件不应直接推送给主角");
        assertTrue(service.publicEvents(st).isEmpty(), "隐藏事件不应出现在玩家可见列表");
        verify(turnStateApplier).applyFlags(eq(st), any());
        verify(eventActorStore, never()).save(any());
        assertEquals(1, eventIds.size());
        assertTrue(String.valueOf(st.getData().get("scheduledNotices")).contains("敌人在暗处换岗"));
    }

    @Test
    void rejectsPastOrInvalidSchedulesAndCapsPerTurn() throws Exception {
        var deltas = om.readTree("""
                {"scheduled_events":[
                  {"event":"事件1","inMinutes":10},
                  {"event":"事件2","inMinutes":20},
                  {"event":"事件3","inMinutes":30},
                  {"event":"事件4","inMinutes":40},
                  {"event":"过去事件","day":1,"hour":7,"minute":0},
                  {"event":"缺时间"}
                ]}
                """);
        assertEquals(3, service.scheduleFromDeltas(st, deltas, 1), "每回合最多登记 3 条，过去/无效时间应忽略");
        List<Map<String, Object>> rows = publicRows();
        assertEquals(3, rows.size());
        assertTrue(rows.stream().noneMatch(r -> "过去事件".equals(r.get("event"))));
        assertTrue(rows.stream().noneMatch(r -> "缺时间".equals(r.get("event"))));
        // 重复登记同一时间同一事件应忽略
        var dup = om.readTree("""
                {"scheduled_events":[{"event":"事件1","inMinutes":10}]}
                """);
        assertEquals(0, service.scheduleFromDeltas(st, dup, 2));
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> publicRows() {
        Object raw = st.getData().get(ScheduledEventService.KEY);
        return raw instanceof List<?> l ? (List<Map<String, Object>>) l : List.of();
    }
}
