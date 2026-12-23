package com.lingdi.repo;

import com.lingdi.entity.Event;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EventRepo extends JpaRepository<Event, String> {
    List<Event> findAllByOrderByDayDescHourDescMinuteDesc();
}
