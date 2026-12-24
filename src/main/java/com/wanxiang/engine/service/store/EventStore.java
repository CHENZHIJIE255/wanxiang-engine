package com.wanxiang.engine.service.store;

import com.wanxiang.engine.entity.Event;
import com.wanxiang.engine.entity.EventActor;

import java.util.List;

/** 事件与事件参与者写路径端口。 */
public interface EventStore {

    Event save(Event event);

    EventActor saveEventActor(EventActor eventActor);

    List<EventActor> findEventActorsByActorId(String actorId);

    List<Event> findAllByOrderByDayDescHourDescMinuteDesc();
}
