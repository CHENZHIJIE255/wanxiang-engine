package com.lingdi.repo;

import com.lingdi.entity.EventActor;
import com.lingdi.entity.EventActorId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EventActorRepo extends JpaRepository<EventActor, EventActorId> {
    List<EventActor> findByActorId(String actorId);
    List<EventActor> findByEventId(String eventId);
}
