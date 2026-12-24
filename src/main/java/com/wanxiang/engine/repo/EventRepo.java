package com.wanxiang.engine.repo;

import com.wanxiang.engine.adapter.persistence.entity.EventEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EventRepo extends JpaRepository<EventEntity, String> {
    List<EventEntity> findAllByOrderByDayDescHourDescMinuteDesc();
}
