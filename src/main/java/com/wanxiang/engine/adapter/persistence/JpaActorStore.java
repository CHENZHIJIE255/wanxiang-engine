package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.ActorEntity;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.repo.ActorRepo;
import com.wanxiang.engine.service.store.ActorStore;
import lombok.RequiredArgsConstructor;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** ActorStore 的 JPA 适配器：领域 Actor 与 ActorEntity 通过 ActorMapper 隔离。 */
@Component
@RequiredArgsConstructor
public class JpaActorStore implements ActorStore {

    private final ActorRepo actorRepo;
    private final ActorMapper mapper;

    @Override
    public Optional<Actor> findById(String id) {
        if (id == null || id.isBlank()) return Optional.empty();
        return actorRepo.findById(id).map(mapper::toDomain);
    }

    @Override
    public Optional<Actor> findByName(String name) {
        if (name == null || name.isBlank()) return Optional.empty();
        return actorRepo.findByName(name).map(mapper::toDomain);
    }

    @Override
    public List<Actor> findByKind(ActorKind kind) {
        return kind == null ? List.of() : actorRepo.findByKind(kind).stream().map(mapper::toDomain).toList();
    }

    @Override
    public List<Actor> findAll() {
        return actorRepo.findAll().stream().map(mapper::toDomain).toList();
    }

    @Override
    public Actor save(Actor actor) {
        if (actor == null) throw new IllegalArgumentException("Actor is required");
        ActorEntity existing = actor.getId() == null ? null : actorRepo.findById(actor.getId()).orElse(null);
        ActorEntity saved;
        if (existing != null) {
            if (actor.getVersion() != null && !Objects.equals(actor.getVersion(), existing.getVersion())) {
                throw new ObjectOptimisticLockingFailureException(ActorEntity.class, actor.getId());
            }
            mapper.copyInto(actor, existing);
            saved = actorRepo.save(existing);
        } else {
            ActorEntity entity = mapper.toEntity(actor);
            entity.setVersion(null);
            saved = actorRepo.save(entity);
        }
        actor.setVersion(saved.getVersion());
        return mapper.toDomain(saved);
    }

    @Override
    public List<Actor> saveAll(List<Actor> actors) {
        List<Actor> out = new ArrayList<>();
        if (actors == null) return out;
        for (Actor actor : actors) out.add(save(actor));
        return out;
    }

    @Override
    public void delete(Actor actor) {
        if (actor == null || actor.getId() == null) return;
        actorRepo.findById(actor.getId()).ifPresent(actorRepo::delete);
    }

    @Override
    public void deleteById(String id) {
        if (id != null && !id.isBlank()) actorRepo.deleteById(id);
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
