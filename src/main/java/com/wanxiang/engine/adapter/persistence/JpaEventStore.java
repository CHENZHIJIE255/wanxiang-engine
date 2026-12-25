package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.EventActorId;
import com.wanxiang.engine.adapter.persistence.entity.EventEntity;
import com.wanxiang.engine.domain.event.Event;
import com.wanxiang.engine.domain.event.EventActor;
import com.wanxiang.engine.repo.EventActorRepo;
import com.wanxiang.engine.repo.EventRepo;
import com.wanxiang.engine.service.store.EventStore;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/** EventStore 的 JPA 适配器：事件与事件参与者领域模型均与 JPA 实体隔离。 */
@Component
@RequiredArgsConstructor
public class JpaEventStore implements EventStore {

    private final EventRepo eventRepo;
    private final EventActorRepo eventActorRepo;
    private final EventMapper mapper;
    private final EventActorMapper eventActorMapper;

    @Override
    public Event save(Event event) {
        return mapper.toDomain(eventRepo.save(mapper.toEntity(event)));
    }

    @Override
    public List<Event> saveAll(List<Event> events) {
        return eventRepo.saveAll(events.stream().map(mapper::toEntity).toList())
                .stream().map(mapper::toDomain).toList();
    }

    @Override
    public List<Event> findAll() {
        return eventRepo.findAll().stream().map(mapper::toDomain).toList();
    }

    @Override
    public List<Event> findAllByOrderByDayDescHourDescMinuteDesc() {
        return eventRepo.findAllByOrderByDayDescHourDescMinuteDesc().stream().map(mapper::toDomain).toList();
    }

    @Override
    public List<Event> findVisibleByActorIdOrderByTimeDesc(String actorId, int limit) {
        if (actorId == null || actorId.isBlank()) return List.of();
        Pageable pageable = limit > 0 ? PageRequest.of(0, limit) : Pageable.unpaged();
        return eventRepo.findVisibleByActorIdOrderByTimeDesc(actorId, pageable).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public Optional<Event> findById(String id) {
        if (id == null || id.isBlank()) return Optional.empty();
        return eventRepo.findById(id).map(mapper::toDomain);
    }

    @Override
    public boolean existsById(String id) {
        return id != null && !id.isBlank() && eventRepo.existsById(id);
    }

    @Override
    public long count() {
        return eventRepo.count();
    }

    @Override
    public void deleteById(String id) {
        if (id != null && !id.isBlank()) eventRepo.deleteById(id);
    }

    @Override
    public void deleteAll() {
        eventRepo.deleteAll();
    }

    @Override
    public EventActor saveEventActor(EventActor eventActor) {
        return eventActorMapper.toDomain(eventActorRepo.save(eventActorMapper.toEntity(eventActor)));
    }

    @Override
    public List<EventActor> saveAllEventActors(List<EventActor> eventActors) {
        return eventActorRepo.saveAll(eventActors.stream().map(eventActorMapper::toEntity).toList())
                .stream().map(eventActorMapper::toDomain).toList();
    }

    @Override
    public List<EventActor> findAllEventActors() {
        return eventActorRepo.findAll().stream().map(eventActorMapper::toDomain).toList();
    }

    @Override
    public List<EventActor> findEventActorsByActorId(String actorId) {
        if (actorId == null || actorId.isBlank()) return List.of();
        return eventActorRepo.findByActorId(actorId).stream().map(eventActorMapper::toDomain).toList();
    }

    @Override
    public List<EventActor> findEventActorsByEventId(String eventId) {
        if (eventId == null || eventId.isBlank()) return List.of();
        return eventActorRepo.findByEventId(eventId).stream().map(eventActorMapper::toDomain).toList();
    }

    @Override
    public void deleteEventActor(EventActor eventActor) {
        if (eventActor == null) return;
        eventActorRepo.deleteById(new EventActorId(eventActor.getEventId(), eventActor.getActorId(), eventActor.getRole()));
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
