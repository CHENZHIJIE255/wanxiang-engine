package com.wanxiang.engine.service.store;

import com.wanxiang.engine.domain.event.Event;
import com.wanxiang.engine.domain.event.EventActor;

import java.util.List;
import java.util.Optional;

/** 事件与事件参与者写路径端口。 */
public interface EventStore {

    Event save(Event event);

    List<Event> saveAll(List<Event> events);

    List<Event> findAll();

    List<Event> findAllByOrderByDayDescHourDescMinuteDesc();

    /** 某角色作为参与者/目击者可见的事件，按时间倒序；limit <= 0 表示不限制数量。 */
    List<Event> findVisibleByActorIdOrderByTimeDesc(String actorId, int limit);

    Optional<Event> findById(String id);

    boolean existsById(String id);

    long count();

    void deleteById(String id);

    void deleteAll();

    EventActor saveEventActor(EventActor eventActor);

    List<EventActor> saveAllEventActors(List<EventActor> eventActors);

    List<EventActor> findAllEventActors();

    List<EventActor> findEventActorsByActorId(String actorId);

    List<EventActor> findEventActorsByEventId(String eventId);

    void deleteEventActor(EventActor eventActor);

    void deleteAllEventActors();

    void flush();
}
