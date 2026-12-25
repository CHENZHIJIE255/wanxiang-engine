package com.wanxiang.engine.repo;

import com.wanxiang.engine.adapter.persistence.entity.EventEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface EventRepo extends JpaRepository<EventEntity, String> {
    List<EventEntity> findAllByOrderByDayDescHourDescMinuteDesc();

    @Query("""
            select e from EventEntity e
            where exists (
                select ea.eventId from EventActorEntity ea
                where ea.eventId = e.id and ea.actorId = :actorId
            )
            order by e.day desc, e.hour desc, e.minute desc
            """)
    List<EventEntity> findVisibleByActorIdOrderByTimeDesc(@Param("actorId") String actorId, Pageable pageable);
}
