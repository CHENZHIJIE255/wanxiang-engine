package com.wanxiang.engine.service.store;

import com.wanxiang.engine.entity.Event;
import com.wanxiang.engine.entity.EventActor;

import java.util.List;

/** 事件与事件参与者写路径端口。 */
public interface EventStore {

    Event save(Event event);

    List<Event> saveAll(List<Event> events);

    List<Event> findAll();

    List<Event> findAllByOrderByDayDescHourDescMinuteDesc();

    void deleteAll();

    EventActor saveEventActor(EventActor eventActor);

    List<EventActor> saveAllEventActors(List<EventActor> eventActors);

    List<EventActor> findAllEventActors();

    List<EventActor> findEventActorsByActorId(String actorId);

    void deleteEventActor(EventActor eventActor);

    void deleteAllEventActors();

    void flush();
}
