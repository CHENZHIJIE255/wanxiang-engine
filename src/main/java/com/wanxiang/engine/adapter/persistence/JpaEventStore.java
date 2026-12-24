package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.entity.Event;
import com.wanxiang.engine.entity.EventActor;
import com.wanxiang.engine.repo.EventActorRepo;
import com.wanxiang.engine.repo.EventRepo;
import com.wanxiang.engine.service.store.EventStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/** EventStore 的 JPA 适配器。 */
@Component
@RequiredArgsConstructor
public class JpaEventStore implements EventStore {

    private final EventRepo eventRepo;
    private final EventActorRepo eventActorRepo;

    @Override
    public Event save(Event event) {
        return eventRepo.save(event);
    }

    @Override
    public List<Event> saveAll(List<Event> events) {
        return eventRepo.saveAll(events);
    }

    @Override
    public List<Event> findAll() {
        return eventRepo.findAll();
    }

    @Override
    public List<Event> findAllByOrderByDayDescHourDescMinuteDesc() {
        return eventRepo.findAllByOrderByDayDescHourDescMinuteDesc();
    }

    @Override
    public void deleteAll() {
        eventRepo.deleteAll();
    }

    @Override
    public EventActor saveEventActor(EventActor eventActor) {
        return eventActorRepo.save(eventActor);
    }

    @Override
    public List<EventActor> saveAllEventActors(List<EventActor> eventActors) {
        return eventActorRepo.saveAll(eventActors);
    }

    @Override
    public List<EventActor> findAllEventActors() {
        return eventActorRepo.findAll();
    }

    @Override
    public List<EventActor> findEventActorsByActorId(String actorId) {
        if (actorId == null || actorId.isBlank()) return List.of();
        return eventActorRepo.findByActorId(actorId);
    }

    @Override
    public void deleteEventActor(EventActor eventActor) {
        eventActorRepo.delete(eventActor);
    }

    @Override
    public void deleteAllEventActors() {
        eventActorRepo.deleteAll();
    }

    @Override
    public void flush() {
        eventRepo.flush();
    }
}
