package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.entity.Actor;
import com.wanxiang.engine.entity.ActorKind;
import com.wanxiang.engine.repo.ActorRepo;
import com.wanxiang.engine.service.store.ActorStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/** ActorStore 的 JPA 适配器。 */
@Component
@RequiredArgsConstructor
public class JpaActorStore implements ActorStore {

    private final ActorRepo actorRepo;

    @Override
    public Optional<Actor> findById(String id) {
        if (id == null || id.isBlank()) return Optional.empty();
        return actorRepo.findById(id);
    }

    @Override
    public List<Actor> findByKind(ActorKind kind) {
        return kind == null ? List.of() : actorRepo.findByKind(kind);
    }

    @Override
    public List<Actor> findAll() {
        return actorRepo.findAll();
    }

    @Override
    public Actor save(Actor actor) {
        return actorRepo.save(actor);
    }

    @Override
    public List<Actor> saveAll(List<Actor> actors) {
        return actorRepo.saveAll(actors);
    }

    @Override
    public void delete(Actor actor) {
        actorRepo.delete(actor);
    }

    @Override
    public boolean existsById(String id) {
        return id != null && !id.isBlank() && actorRepo.existsById(id);
    }

    @Override
    public long count() {
        return actorRepo.count();
    }

    @Override
    public void deleteAll() {
        actorRepo.deleteAll();
    }

    @Override
    public void flush() {
        actorRepo.flush();
    }
}
