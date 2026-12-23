package com.wanxiang.engine.repo;

import com.wanxiang.engine.entity.EventActor;
import com.wanxiang.engine.entity.EventActorId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EventActorRepo extends JpaRepository<EventActor, EventActorId> {
    List<EventActor> findByActorId(String actorId);
    List<EventActor> findByEventId(String eventId);
}
