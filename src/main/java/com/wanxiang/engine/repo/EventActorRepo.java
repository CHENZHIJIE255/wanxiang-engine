package com.wanxiang.engine.repo;

import com.wanxiang.engine.adapter.persistence.entity.EventActorEntity;
import com.wanxiang.engine.adapter.persistence.entity.EventActorId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EventActorRepo extends JpaRepository<EventActorEntity, EventActorId> {
    List<EventActorEntity> findByActorId(String actorId);
    List<EventActorEntity> findByEventId(String eventId);
}
