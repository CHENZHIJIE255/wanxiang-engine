package com.wanxiang.engine.repo;

import com.wanxiang.engine.entity.Event;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EventRepo extends JpaRepository<Event, String> {
    List<Event> findAllByOrderByDayDescHourDescMinuteDesc();
}
